import https from 'node:https';
import crypto from 'node:crypto';
import util from 'node:util';
import { loadConfig } from './config.js';

const config = loadConfig();

if (config.geminiApiKey.includes('your-google-ai-studio-api-key')) {
  console.error('ERROR: GEMINI_API_KEY in .env is still a placeholder value.');
  process.exit(1);
}

console.log(`Configured model: ${config.model}`);
console.log(`Key prefix: ${config.geminiApiKey.slice(0, 6)}...`);

for (const version of ['v1beta', 'v1alpha']) {
  const res = await fetch(`https://generativelanguage.googleapis.com/${version}/models?pageSize=200`, {
    headers: { 'x-goog-api-key': config.geminiApiKey },
  });
  if (!res.ok) {
    console.log(`/${version}/models -> HTTP ${res.status}: ${await res.text()}`);
    continue;
  }
  const data = await res.json();
  const models = data.models || [];
  const bidi = models
    .filter((m) => (m.supportedGenerationMethods || []).includes('bidiGenerateContent'))
    .map((m) => m.name);
  const liveNamed = models
    .filter((m) => /live|native-audio|2\.0-flash|2\.5-flash|gemini-4/i.test(m.name))
    .map((m) => `${m.name} [${(m.supportedGenerationMethods || []).join(', ')}]`);

  console.log(`/${version}/models count=${models.length}`);
  console.log(`  bidiGenerateContent models:`, bidi.length ? bidi : '(none)');
  console.log(`  candidate flash/live models:`, liveNamed.slice(0, 15));
}

async function probeUpgrade(path, useHeaderAuth) {
  return new Promise((resolve) => {
    const headers = {
      Connection: 'Upgrade',
      Upgrade: 'websocket',
      'Sec-WebSocket-Version': '13',
      'Sec-WebSocket-Key': crypto.randomBytes(16).toString('base64'),
    };
    let fullPath = path;
    if (useHeaderAuth) {
      headers['x-goog-api-key'] = config.geminiApiKey;
    } else {
      fullPath += `?key=${encodeURIComponent(config.geminiApiKey)}`;
    }

    const req = https.request({
      hostname: 'generativelanguage.googleapis.com',
      port: 443,
      path: fullPath,
      method: 'GET',
      headers,
    });

    req.on('upgrade', (_res, socket) => {
      console.log(`Upgrade SUCCEEDED (${useHeaderAuth ? 'header' : 'query'} on ${path})`);
      socket.destroy();
      resolve(true);
    });

    req.on('response', (res) => {
      let body = '';
      res.on('data', (d) => (body += d));
      res.on('end', () => {
        console.log(
          `Upgrade REJECTED (${useHeaderAuth ? 'header' : 'query'} on ${path}) -> HTTP ${res.statusCode}: ${body}`
        );
        resolve(false);
      });
    });

    req.on('error', (err) => {
      console.log(`Upgrade ERROR (${useHeaderAuth ? 'header' : 'query'} on ${path}):`, err.message);
      resolve(false);
    });

    req.end();
  });
}

const v1betaPath = '/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent';
const v1alphaPath = '/ws/google.ai.generativelanguage.v1alpha.GenerativeService.BidiGenerateContent';

console.log('\nProbing WebSocket HTTP upgrade...');
await probeUpgrade(v1betaPath, false);
await probeUpgrade(v1betaPath, true);
await probeUpgrade(v1alphaPath, true);

console.log(`\nTesting full WebSocket + setup with model=${config.model}...`);
const endpoint =
  `wss://generativelanguage.googleapis.com${v1betaPath}?key=${encodeURIComponent(config.geminiApiKey)}`;
const ws = new WebSocket(endpoint);

const timeout = setTimeout(() => {
  console.error('Timed out waiting for Gemini Live handshake/setup.');
  ws.close();
  process.exit(1);
}, 10000);

ws.addEventListener('open', () => {
  console.log('WebSocket OPEN! Sending setup...');
  ws.send(
    JSON.stringify({
      setup: {
        model: config.model,
        generationConfig: { responseModalities: ['AUDIO'] },
      },
    })
  );
});

ws.addEventListener('message', async (event) => {
  const text =
    typeof event.data === 'string'
      ? event.data
      : typeof event.data?.text === 'function'
        ? await event.data.text()
        : Buffer.from(event.data).toString('utf8');
  console.log('Received from Gemini Live:', text);
  if (text.includes('setupComplete')) {
    console.log('SUCCESS: Gemini Live setupComplete received!');
    clearTimeout(timeout);
    ws.close(1000, 'Diagnostic complete');
    process.exit(0);
  }
});

ws.addEventListener('error', (event) => {
  console.error('WebSocket ERROR detail:', util.inspect(event, { depth: 5 }));
});

ws.addEventListener('close', (event) => {
  clearTimeout(timeout);
  console.log(`WebSocket CLOSED: code=${event.code}, reason=${event.reason || '(none)'}`);
  if (event.code !== 1000) {
    process.exit(1);
  }
});
