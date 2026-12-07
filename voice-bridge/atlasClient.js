const REQUEST_TIMEOUT_MS = 8000;

export function normalizeAccountNumber(raw) {
  return String(raw ?? '').replace(/\s+/g, '').trim();
}

export function normalizePaymentReference(raw) {
  return String(raw ?? '')
    .trim()
    .toUpperCase()
    .replace(/\s+/g, '-');
}

/**
 * Calls the Atlas Assist payment investigation endpoint on behalf of the
 * server-configured tenant (never trusting spoken details as auth).
 */
export async function investigatePayment({ baseUrl, token, accountNumber, paymentReference }) {
  const cleanAccount = normalizeAccountNumber(accountNumber);
  const cleanReference = normalizePaymentReference(paymentReference);

  if (!cleanAccount || !cleanReference) {
    return {
      ok: false,
      code: 'VALIDATION_ERROR',
      message: 'Both account number and payment reference are required.',
    };
  }

  return requestJson({
    url: `${baseUrl}/api/payment-investigations`,
    method: 'POST',
    token,
    body: {
      accountNumber: cleanAccount,
      paymentReference: cleanReference,
    },
  });
}

/**
 * Creates a support case with a deterministic Idempotency-Key scoped to the
 * call and investigation ID so retries within the same call are idempotent.
 */
export async function createSupportCase({
  baseUrl,
  token,
  investigationId,
  notes,
  idempotencyKey,
}) {
  const cleanId = String(investigationId ?? '').trim();
  if (!cleanId) {
    return {
      ok: false,
      code: 'VALIDATION_ERROR',
      message: 'investigationId is required to create a support case.',
    };
  }
  const cleanNotes = String(notes ?? '').trim().slice(0, 1000);

  return requestJson({
    url: `${baseUrl}/api/support-cases`,
    method: 'POST',
    token,
    extraHeaders: {
      'Idempotency-Key': String(idempotencyKey).slice(0, 100),
    },
    body: {
      investigationId: cleanId,
      notes: cleanNotes || 'Created via AI voice assistant after caller confirmation',
    },
  });
}

async function requestJson({ url, method, token, body, extraHeaders = {} }) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS);

  try {
    const response = await fetch(url, {
      method,
      headers: {
        Authorization: `Bearer ${token}`,
        'Content-Type': 'application/json',
        ...extraHeaders,
      },
      body: JSON.stringify(body),
      signal: controller.signal,
    });

    const text = await response.text();
    let payload = null;
    if (text) {
      try {
        payload = JSON.parse(text);
      } catch {
        payload = { raw: text };
      }
    }

    if (response.ok) {
      return { ok: true, status: response.status, data: payload };
    }

    return {
      ok: false,
      status: response.status,
      code: mapHttpErrorCode(response.status),
      message: payload?.detail || payload?.title || `Backend returned HTTP ${response.status}`,
      details: payload,
    };
  } catch (err) {
    const isTimeout = err?.name === 'AbortError';
    return {
      ok: false,
      code: isTimeout ? 'BACKEND_TIMEOUT' : 'BACKEND_UNREACHABLE',
      message: isTimeout
        ? 'The payment investigation backend timed out.'
        : 'Could not reach the payment investigation backend.',
    };
  } finally {
    clearTimeout(timer);
  }
}

function mapHttpErrorCode(status) {
  switch (status) {
    case 400:
      return 'VALIDATION_ERROR';
    case 401:
      return 'UNAUTHORIZED';
    case 404:
      return 'NOT_FOUND';
    case 409:
      return 'IDEMPOTENCY_CONFLICT';
    case 422:
      return 'INELIGIBLE_CASE';
    default:
      return 'BACKEND_ERROR';
  }
}
