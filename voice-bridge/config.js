import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT_ENV_PATH = path.resolve(__dirname, '..', '.env');

/**
 * Loads key=value pairs from ../.env into process.env without overwriting
 * variables already supplied by the shell or container runtime.
 */
function loadDotEnv(envPath = ROOT_ENV_PATH) {
  if (!fs.existsSync(envPath)) {
    return;
  }
  const lines = fs.readFileSync(envPath, 'utf8').split(/\r?\n/);
  for (const rawLine of lines) {
    const line = rawLine.trim();
    if (!line || line.startsWith('#')) {
      continue;
    }
    const eqIdx = line.indexOf('=');
    if (eqIdx <= 0) {
      continue;
    }
    const key = line.slice(0, eqIdx).trim();
    let value = line.slice(eqIdx + 1).trim();
    if (
      (value.startsWith('"') && value.endsWith('"')) ||
      (value.startsWith("'") && value.endsWith("'"))
    ) {
      value = value.slice(1, -1);
    }
    if (process.env[key] === undefined) {
      process.env[key] = value;
    }
  }
}

export function loadConfig() {
  loadDotEnv();

  const geminiApiKey = (process.env.GEMINI_API_KEY || process.env.AI_VOICE_API_KEY || '').trim();
  const tenantToken = (
    process.env.ATLAS_VOICE_TENANT_TOKEN ||
    process.env.VOICE_TENANT_TOKEN ||
    ''
  ).trim();
  const atlasApiBaseUrl = (process.env.ATLAS_API_BASE_URL || 'http://localhost:8080')
    .trim()
    .replace(/\/+$/, '');
  const port = Number.parseInt(process.env.VOICE_BRIDGE_PORT || '9092', 10);
  const host = (process.env.VOICE_BRIDGE_HOST || '0.0.0.0').trim();
  const model = normalizeModelName(process.env.GEMINI_LIVE_MODEL || 'models/gemini-4-live');
  const voiceName = (process.env.GEMINI_VOICE_NAME || 'Puck').trim();

  if (!Number.isInteger(port) || port <= 0 || port > 65535) {
    throw new Error(`Invalid VOICE_BRIDGE_PORT: ${process.env.VOICE_BRIDGE_PORT}`);
  }
  if (!geminiApiKey) {
    throw new Error(
      'Missing GEMINI_API_KEY (or AI_VOICE_API_KEY) environment variable.'
    );
  }
  if (!tenantToken) {
    throw new Error(
      'Missing ATLAS_VOICE_TENANT_TOKEN (or VOICE_TENANT_TOKEN) environment variable.'
    );
  }

  return {
    host,
    port,
    geminiApiKey,
    model,
    voiceName,
    atlasApiBaseUrl,
    tenantToken,
  };
}

function normalizeModelName(raw) {
  const trimmed = raw.trim();
  return trimmed.startsWith('models/') ? trimmed : `models/${trimmed}`;
}
