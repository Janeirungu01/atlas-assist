import net from 'node:net';
import crypto from 'node:crypto';
import {
  AudioSocketFrameParser,
  MSG_AUDIO,
  MSG_DTMF,
  MSG_ERROR,
  MSG_HANGUP,
  MSG_UUID,
  OutboundPcmPacer,
  encodeAudioSocketFrame,
  formatUuidBytes,
} from './audio.js';
import { createSupportCase, investigatePayment } from './atlasClient.js';
import { loadConfig } from './config.js';
import { GeminiLiveSession } from './geminiLiveSession.js';

const config = loadConfig();

const server = net.createServer((socket) => {
  handleAsteriskConnection(socket, config);
});

server.on('error', (err) => {
  console.error('[voice-bridge] TCP server error:', err.message);
  process.exitCode = 1;
});

server.listen(config.port, config.host, () => {
  console.log(
    `[voice-bridge] Listening for Asterisk AudioSocket on ${config.host}:${config.port} ` +
      `(backend=${config.atlasApiBaseUrl}, model=${config.model})`
  );
});

function handleAsteriskConnection(socket, cfg) {
  let callUuid = crypto.randomUUID();
  let sessionStarted = false;
  let cleanedUp = false;

  // Defense-in-depth: track eligible investigations returned in this call
  const investigationsById = new Map();

  const parser = new AudioSocketFrameParser();
  const pacer = new OutboundPcmPacer((frame) => {
    if (!socket.destroyed && socket.writable) {
      socket.write(frame);
    }
  });

  let gemini = null;

  const cleanup = (sendHangup = false) => {
    if (cleanedUp) {
      return;
    }
    cleanedUp = true;
    pacer.stop();
    gemini?.close();
    if (sendHangup && !socket.destroyed && socket.writable) {
      socket.write(encodeAudioSocketFrame(MSG_HANGUP));
    }
    if (!socket.destroyed) {
      socket.end();
    }
    console.log(`[call=${callUuid}] Call session closed`);
  };

  const startGemini = () => {
    if (sessionStarted) {
      return;
    }
    sessionStarted = true;
    pacer.start();

    gemini = new GeminiLiveSession({
      config: cfg,
      callUuid,
      onAudio8k: (pcm8k) => pacer.enqueue(pcm8k),
      onInterrupted: () => pacer.clear(),
      onToolCall: async (name, args) => {
        if (name === 'investigate_payment') {
          console.log(
            `[call=${callUuid}] Tool investigate_payment account=${args.accountNumber} ref=${args.paymentReference}`
          );
          const result = await investigatePayment({
            baseUrl: cfg.atlasApiBaseUrl,
            token: cfg.tenantToken,
            accountNumber: args.accountNumber,
            paymentReference: args.paymentReference,
          });
          if (result.ok && result.data?.id) {
            investigationsById.set(result.data.id, result.data);
          }
          return result;
        }

        if (name === 'create_support_case') {
          if (args.callerConfirmed !== true) {
            return {
              ok: false,
              code: 'CONFIRMATION_REQUIRED',
              message: 'Ask the caller for explicit confirmation before creating a support case.',
            };
          }
          const investigation = investigationsById.get(args.investigationId);
          if (!investigation) {
            return {
              ok: false,
              code: 'UNKNOWN_INVESTIGATION',
              message: 'No matching investigation found in this call. Investigate the payment first.',
            };
          }
          if (!investigation.caseEligible) {
            return {
              ok: false,
              code: 'INELIGIBLE_CASE',
              message: `Investigation outcome ${investigation.outcome} is not eligible for a support case.`,
            };
          }

          const idempotencyKey = `voice-${callUuid}-${args.investigationId}`;
          console.log(
            `[call=${callUuid}] Tool create_support_case investigationId=${args.investigationId} key=${idempotencyKey}`
          );
          return createSupportCase({
            baseUrl: cfg.atlasApiBaseUrl,
            token: cfg.tenantToken,
            investigationId: args.investigationId,
            notes: args.notes,
            idempotencyKey,
          });
        }

        return {
          ok: false,
          code: 'UNKNOWN_TOOL',
          message: `Unsupported tool: ${name}`,
        };
      },
      onClose: (abnormal) => {
        if (abnormal) {
          console.warn(`[call=${callUuid}] Gemini session ended unexpectedly; hanging up call.`);
        }
        cleanup(true);
      },
    });

    gemini.connect();
  };

  socket.on('data', (chunk) => {
    const frames = parser.push(chunk);
    for (const frame of frames) {
      if (frame.type === MSG_UUID) {
        const parsed = formatUuidBytes(frame.payload);
        if (parsed) {
          callUuid = parsed;
        }
        console.log(`[call=${callUuid}] AudioSocket connected`);
        startGemini();
      } else if (frame.type === MSG_AUDIO) {
        if (!sessionStarted) {
          startGemini();
        }
        gemini?.sendCallerAudio8k(frame.payload);
      } else if (frame.type === MSG_DTMF) {
        const digit = frame.payload.toString('ascii');
        console.log(`[call=${callUuid}] DTMF received: ${digit}`);
      } else if (frame.type === MSG_ERROR) {
        console.error(`[call=${callUuid}] AudioSocket error frame received`);
        cleanup(false);
        return;
      } else if (frame.type === MSG_HANGUP) {
        console.log(`[call=${callUuid}] Asterisk sent hangup`);
        cleanup(false);
        return;
      }
    }
  });

  socket.on('end', () => cleanup(false));
  socket.on('close', () => cleanup(false));
  socket.on('error', (err) => {
    console.error(`[call=${callUuid}] Socket error:`, err.message);
    cleanup(false);
  });
}
