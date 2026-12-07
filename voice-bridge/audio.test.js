import test from 'node:test';
import assert from 'node:assert/strict';
import {
  AudioSocketFrameParser,
  MSG_AUDIO,
  MSG_UUID,
  downsample24kTo8k,
  encodeAudioSocketFrame,
  formatUuidBytes,
  upsample8kTo16k,
} from './audio.js';
import { normalizeAccountNumber, normalizePaymentReference } from './atlasClient.js';

test('AudioSocketFrameParser handles split TCP chunks and multiple frames', () => {
  const parser = new AudioSocketFrameParser();
  const uuidBytes = Buffer.from('c2323524123456789abcdef012345678', 'hex');
  const frame1 = encodeAudioSocketFrame(MSG_UUID, uuidBytes);
  const audioPayload = Buffer.alloc(320, 0x11);
  const frame2 = encodeAudioSocketFrame(MSG_AUDIO, audioPayload);
  const combined = Buffer.concat([frame1, frame2]);

  // Split right in the middle of frame1 and frame2
  const firstHalf = parser.push(combined.subarray(0, 10));
  assert.equal(firstHalf.length, 0);

  const secondHalf = parser.push(combined.subarray(10));
  assert.equal(secondHalf.length, 2);
  assert.equal(secondHalf[0].type, MSG_UUID);
  assert.equal(formatUuidBytes(secondHalf[0].payload), 'c2323524-1234-5678-9abc-def012345678');
  assert.equal(secondHalf[1].type, MSG_AUDIO);
  assert.equal(secondHalf[1].payload.length, 320);
});

test('upsample8kTo16k doubles sample count cleanly', () => {
  const inBuf = Buffer.alloc(4);
  inBuf.writeInt16LE(1000, 0);
  inBuf.writeInt16LE(2000, 2);

  const outBuf = upsample8kTo16k(inBuf);
  assert.equal(outBuf.length, 8);
  assert.equal(outBuf.readInt16LE(0), 1000);
  assert.equal(outBuf.readInt16LE(2), 1500);
  assert.equal(outBuf.readInt16LE(4), 2000);
  assert.equal(outBuf.readInt16LE(6), 2000);
});

test('downsample24kTo8k reduces 3 samples to 1 averaged sample', () => {
  const inBuf = Buffer.alloc(6);
  inBuf.writeInt16LE(300, 0);
  inBuf.writeInt16LE(600, 2);
  inBuf.writeInt16LE(900, 4);

  const outBuf = downsample24kTo8k(inBuf);
  assert.equal(outBuf.length, 2);
  assert.equal(outBuf.readInt16LE(0), 600);
});

test('normalization trims whitespace and uppercases payment references', () => {
  assert.equal(normalizeAccountNumber(' 100 1001 '), '1001001');
  assert.equal(normalizePaymentReference(' pay applied notoken '), 'PAY-APPLIED-NOTOKEN');
  assert.equal(normalizePaymentReference('pay-applied-ok'), 'PAY-APPLIED-OK');
});
