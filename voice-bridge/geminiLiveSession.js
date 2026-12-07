import { downsample24kTo8k, upsample8kTo16k } from './audio.js';

const SYSTEM_INSTRUCTION = `You are Atlas Assist, a polite, concise AI customer support voice assistant handling payment investigations over the phone.

Follow these rules strictly:
1. Greet the caller briefly and ask for both their account number and payment reference.
2. Voice recognition can mishear IDs. Payment references look like PAY-APPLIED-OK, PAY-APPLIED-NOTOKEN, PAY-PENDING-01, PAY-REVERSED-01, PAY-MISSING-99, or PAY-UNAVAILABLE (uppercase words/numbers joined by hyphens). Account numbers are digits like 1001001.
   - If the caller's speech is unclear, noisy, or ambiguous, ask them to repeat or spell out the account number or payment reference before calling any tool.
3. Once you have both values, call investigate_payment(accountNumber, paymentReference).
4. Explain ONLY the exact result returned by investigate_payment. NEVER invent, guess, or assume a payment status, token, or case ID.
   - If the backend says the account was not found (NOT_FOUND / HTTP 404), tell the caller that account number could not be found under this service line and ask them to double-check it.
   - If outcome is APPLIED_TOKEN_AVAILABLE: clearly read back the token character-by-character so it is easy to hear, and explain no support case is needed.
   - If outcome is PENDING: explain the payment is still pending and advise waiting; do NOT offer to create a support case.
   - If outcome is PROVIDER_UNAVAILABLE or if any backend/provider error occurs: state honestly that the payment provider or investigation service is temporarily unavailable and advise trying again later; do NOT report the payment as missing and do NOT create a support case.
   - If caseEligible is true (outcomes APPLIED_TOKEN_MISSING, REVERSED, or NOT_FOUND): explain the result clearly, offer to open a support case of the eligible type, and ASK FOR EXPLICIT CONFIRMATION ("Would you like me to create a support case for this?") BEFORE calling create_support_case.
5. Only call create_support_case AFTER the caller clearly says yes / confirms. Then read back the created support case ID clearly.
6. Keep responses natural, spoken-friendly, and brief (1 to 3 short sentences at a time).`;

const TOOL_DECLARATIONS = [
  {
    functionDeclarations: [
      {
        name: 'investigate_payment',
        description:
          'Investigate a customer payment against the backend using the spoken account number and payment reference.',
        parameters: {
          type: 'OBJECT',
          properties: {
            accountNumber: {
              type: 'STRING',
              description: 'Customer account number, e.g. 1001001',
            },
            paymentReference: {
              type: 'STRING',
              description: 'Payment reference in uppercase hyphenated form, e.g. PAY-APPLIED-NOTOKEN',
            },
          },
          required: ['accountNumber', 'paymentReference'],
        },
      },
      {
        name: 'create_support_case',
        description:
          'Create a support case for an eligible investigation. MUST only be called after the caller explicitly confirms they want a case created.',
        parameters: {
          type: 'OBJECT',
          properties: {
            investigationId: {
              type: 'STRING',
              description: 'The UUID returned by investigate_payment.',
            },
            callerConfirmed: {
              type: 'BOOLEAN',
              description: 'Must be true only after the caller explicitly confirmed creating the case.',
            },
            notes: {
              type: 'STRING',
              description: 'Brief summary of the caller issue for the support case.',
            },
          },
          required: ['investigationId', 'callerConfirmed', 'notes'],
        },
      },
    ],
  },
];

export class GeminiLiveSession {
  #ws = null;
  #ready = false;
  #closed = false;
  #config;
  #callUuid;
  #onAudio8k;
  #onInterrupted;
  #onToolCall;
  #onClose;

  constructor({ config, callUuid, onAudio8k, onInterrupted, onToolCall, onClose }) {
    this.#config = config;
    this.#callUuid = callUuid;
    this.#onAudio8k = onAudio8k;
    this.#onInterrupted = onInterrupted;
    this.#onToolCall = onToolCall;
    this.#onClose = onClose;
  }

  connect() {
    const endpoint =
      'wss://generativelanguage.googleapis.com/ws/' +
      'google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent' +
      `?key=${encodeURIComponent(this.#config.geminiApiKey)}`;

    this.#ws = new WebSocket(endpoint);

    this.#ws.addEventListener('open', () => {
      console.log(`[call=${this.#callUuid}] Connected to Gemini Live (${this.#config.model})`);
      this.#sendJson({
        setup: {
          model: this.#config.model,
          generationConfig: {
            responseModalities: ['AUDIO'],
            speechConfig: {
              voiceConfig: {
                prebuiltVoiceConfig: {
                  voiceName: this.#config.voiceName,
                },
              },
            },
          },
          systemInstruction: {
            parts: [{ text: SYSTEM_INSTRUCTION }],
          },
          tools: TOOL_DECLARATIONS,
        },
      });
    });

    this.#ws.addEventListener('message', (event) => {
      void this.#handleRawMessage(event.data);
    });

    this.#ws.addEventListener('error', (event) => {
      const detail =
        event?.error?.message ||
        event?.message ||
        (event?.error ? String(event.error) : 'unknown WebSocket error');
      console.error(`[call=${this.#callUuid}] Gemini Live WebSocket error:`, detail);
      if (event?.error?.cause) {
        console.error(`[call=${this.#callUuid}] Cause:`, event.error.cause);
      }
    });

    this.#ws.addEventListener('close', (event) => {
      this.#ready = false;
      console.log(
        `[call=${this.#callUuid}] Gemini Live closed (code=${event.code}, reason=${event.reason || 'none'})`
      );
      if (!this.#closed) {
        this.#closed = true;
        this.#onClose?.(event.code !== 1000);
      }
    });
  }

  sendCallerAudio8k(pcm8k) {
    if (!this.#ready || this.#closed || !this.#ws || this.#ws.readyState !== WebSocket.OPEN) {
      return;
    }
    const pcm16k = upsample8kTo16k(pcm8k);
    if (pcm16k.length === 0) {
      return;
    }
    this.#sendJson({
      realtimeInput: {
        audio: {
          mimeType: 'audio/pcm;rate=16000',
          data: pcm16k.toString('base64'),
        },
      },
    });
  }

  close() {
    this.#closed = true;
    this.#ready = false;
    if (this.#ws && (this.#ws.readyState === WebSocket.OPEN || this.#ws.readyState === WebSocket.CONNECTING)) {
      this.#ws.close(1000, 'Call ended');
    }
  }

  async #handleRawMessage(rawData) {
    try {
      const text = await decodeWsPayload(rawData);
      if (!text) {
        return;
      }
      const msg = JSON.parse(text);

      if (msg.setupComplete) {
        this.#ready = true;
        console.log(`[call=${this.#callUuid}] Gemini Live setupComplete — triggering greeting`);
        this.#sendJson({
          clientContent: {
            turns: [
              {
                role: 'user',
                parts: [
                  {
                    text: 'The caller has just connected. Greet them warmly and ask for their account number and payment reference.',
                  },
                ],
              },
            ],
            turnComplete: true,
          },
        });
        return;
      }

      if (msg.serverContent) {
        if (msg.serverContent.interrupted) {
          this.#onInterrupted?.();
        }
        const parts = msg.serverContent.modelTurn?.parts || [];
        for (const part of parts) {
          if (part.inlineData?.data && String(part.inlineData.mimeType || '').startsWith('audio/pcm')) {
            const pcm24k = Buffer.from(part.inlineData.data, 'base64');
            const pcm8k = downsample24kTo8k(pcm24k);
            if (pcm8k.length > 0) {
              this.#onAudio8k?.(pcm8k);
            }
          }
        }
      }

      if (msg.toolCall?.functionCalls?.length) {
        await this.#handleToolCalls(msg.toolCall.functionCalls);
      }
    } catch (err) {
      console.error(`[call=${this.#callUuid}] Failed to process Gemini message:`, err?.message || err);
    }
  }

  async #handleToolCalls(functionCalls) {
    const functionResponses = [];
    for (const call of functionCalls) {
      let result;
      try {
        result = await this.#onToolCall(call.name, call.args || {});
      } catch (err) {
        result = {
          ok: false,
          code: 'TOOL_EXECUTION_ERROR',
          message: err?.message || 'Unexpected error executing backend tool.',
        };
      }
      functionResponses.push({
        id: call.id,
        name: call.name,
        response: result,
      });
    }

    this.#sendJson({
      toolResponse: {
        functionResponses,
      },
    });
  }

  #sendJson(payload) {
    if (this.#ws && this.#ws.readyState === WebSocket.OPEN) {
      this.#ws.send(JSON.stringify(payload));
    }
  }
}

async function decodeWsPayload(data) {
  if (typeof data === 'string') {
    return data;
  }
  if (Buffer.isBuffer(data)) {
    return data.toString('utf8');
  }
  if (data instanceof ArrayBuffer) {
    return Buffer.from(data).toString('utf8');
  }
  if (data && typeof data.text === 'function') {
    return await data.text();
  }
  return null;
}
