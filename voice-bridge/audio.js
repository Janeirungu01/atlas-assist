// Asterisk AudioSocket message types
export const MSG_HANGUP = 0x00;
export const MSG_UUID = 0x01;
export const MSG_DTMF = 0x03;
export const MSG_AUDIO = 0x10;
export const MSG_ERROR = 0xff;

// 8kHz, 16-bit mono PCM -> 160 samples * 2 bytes = 320 bytes per 20ms frame
export const AUDIOSOCKET_FRAME_BYTES = 320;
export const AUDIOSOCKET_FRAME_MS = 20;

/**
 * Parses framed AudioSocket messages: [1-byte type][2-byte big-endian length][payload].
 */
export class AudioSocketFrameParser {
  #buffer = Buffer.alloc(0);

  push(chunk) {
    if (!chunk || chunk.length === 0) {
      return [];
    }
    this.#buffer = this.#buffer.length === 0 ? Buffer.from(chunk) : Buffer.concat([this.#buffer, chunk]);
    const frames = [];

    while (this.#buffer.length >= 3) {
      const type = this.#buffer.readUInt8(0);
      const length = this.#buffer.readUInt16BE(1);
      if (this.#buffer.length < 3 + length) {
        break;
      }
      const payload = Buffer.from(this.#buffer.subarray(3, 3 + length));
      this.#buffer = this.#buffer.subarray(3 + length);
      frames.push({ type, payload });
    }

    return frames;
  }
}

export function encodeAudioSocketFrame(type, payload = Buffer.alloc(0)) {
  const header = Buffer.allocUnsafe(3);
  header.writeUInt8(type, 0);
  header.writeUInt16BE(payload.length, 1);
  return payload.length === 0 ? header : Buffer.concat([header, payload]);
}

export function formatUuidBytes(buf) {
  if (!buf || buf.length !== 16) {
    return null;
  }
  const hex = buf.toString('hex');
  return [
    hex.slice(0, 8),
    hex.slice(8, 12),
    hex.slice(12, 16),
    hex.slice(16, 20),
    hex.slice(20, 32),
  ].join('-');
}

/**
 * Upsamples 8kHz signed 16-bit LE mono PCM to 16kHz using linear interpolation.
 */
export function upsample8kTo16k(pcm8k) {
  const sampleCount = Math.floor(pcm8k.length / 2);
  if (sampleCount === 0) {
    return Buffer.alloc(0);
  }
  const out = Buffer.allocUnsafe(sampleCount * 4);
  for (let i = 0; i < sampleCount; i++) {
    const current = pcm8k.readInt16LE(i * 2);
    const next = i + 1 < sampleCount ? pcm8k.readInt16LE((i + 1) * 2) : current;
    const mid = (current + next) >> 1;
    out.writeInt16LE(current, i * 4);
    out.writeInt16LE(mid, i * 4 + 2);
  }
  return out;
}

/**
 * Downsamples 24kHz signed 16-bit LE mono PCM to 8kHz by averaging 3-sample blocks.
 */
export function downsample24kTo8k(pcm24k) {
  const inSamples = Math.floor(pcm24k.length / 2);
  const outSamples = Math.floor(inSamples / 3);
  if (outSamples === 0) {
    return Buffer.alloc(0);
  }
  const out = Buffer.allocUnsafe(outSamples * 2);
  for (let i = 0; i < outSamples; i++) {
    const base = i * 6;
    const s0 = pcm24k.readInt16LE(base);
    const s1 = pcm24k.readInt16LE(base + 2);
    const s2 = pcm24k.readInt16LE(base + 4);
    const avg = Math.round((s0 + s1 + s2) / 3);
    out.writeInt16LE(avg, i * 2);
  }
  return out;
}

/**
 * Paces queued 8kHz PCM audio out to Asterisk in steady 20ms (320-byte) AudioSocket frames.
 */
export class OutboundPcmPacer {
  #queue = Buffer.alloc(0);
  #timer = null;
  #onFrame;

  constructor(onFrame) {
    this.#onFrame = onFrame;
  }

  start() {
    if (this.#timer) {
      return;
    }
    this.#timer = setInterval(() => {
      if (this.#queue.length === 0) {
        return;
      }
      let frame;
      if (this.#queue.length >= AUDIOSOCKET_FRAME_BYTES) {
        frame = this.#queue.subarray(0, AUDIOSOCKET_FRAME_BYTES);
        this.#queue = this.#queue.subarray(AUDIOSOCKET_FRAME_BYTES);
      } else {
        // Pad final partial tail with silence so frame size stays exact
        frame = Buffer.alloc(AUDIOSOCKET_FRAME_BYTES);
        this.#queue.copy(frame, 0);
        this.#queue = Buffer.alloc(0);
      }
      this.#onFrame(encodeAudioSocketFrame(MSG_AUDIO, frame));
    }, AUDIOSOCKET_FRAME_MS);
  }

  enqueue(pcm8k) {
    if (!pcm8k || pcm8k.length === 0) {
      return;
    }
    this.#queue = this.#queue.length === 0 ? Buffer.from(pcm8k) : Buffer.concat([this.#queue, pcm8k]);
  }

  clear() {
    this.#queue = Buffer.alloc(0);
  }

  stop() {
    if (this.#timer) {
      clearInterval(this.#timer);
      this.#timer = null;
    }
    this.clear();
  }
}
