// Backend ile konuşan ince katman (LLD: ApiClient)
const TIMEOUT_MS = 10000;

// Non-2xx cevaplarda fırlatılır (LLD: ApiError(status, message)).
// code: docs/API.md'deki makine kodu (ör. INVALID_CREDENTIALS); details: koda özgü ek alanlar
// (ör. WRONG_CODE için { attemptsLeft }). Gövdeden okunması 3. adımda eklenecek.
export class ApiError extends Error {
  constructor(status, message, code = null, details = null) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
    this.details = details;
  }
}

async function request(path, options = {}) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), TIMEOUT_MS);

  try {
    const response = await fetch(path, { ...options, signal: controller.signal });
    if (!response.ok) {
      throw new ApiError(response.status, `HTTP ${response.status}`);
    }
    // 202/204 gibi cevaplarda gövde boş olabilir
    const text = await response.text();
    return text ? JSON.parse(text) : null;
  } finally {
    clearTimeout(timer);
  }
}

export function get(path) {
  return request(path);
}

// keepalive: sayfa kapanırken bile isteğin tamamlanması için (gövde ≤ 64 KB olmalı)
export function post(path, body, { keepalive = false } = {}) {
  return request(path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
    keepalive,
  });
}
