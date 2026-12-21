// Backend ile konuşan ince katman (LLD: ApiClient)
const TIMEOUT_MS = 10000;

// API'nin adresi. Boş (varsayılan): aynı origin; yayında frontend'i backend sunar, yerelde Vite /api'yi
// 8080'e yönlendirir. Frontend ayrı bir adreste barındırılırsa derlemede VITE_API_BASE=https://api-adresi
// verilir (backend'de de CORS_ALLOWED_ORIGINS). Sondaki / atılır.
export function apiUrl(path, base = import.meta.env.VITE_API_BASE ?? '') {
  return `${String(base).replace(/\/+$/, '')}${path}`;
}

// Non-2xx cevaplarda fırlatılır (LLD: ApiError(status, message)).
// code: docs/API.md'deki makine kodu (ör. INVALID_CREDENTIALS); details: koda özgü ek alanlar
// (ör. WRONG_CODE için { attemptsLeft }). Gövde JSON değilse (ör. proxy hatası) ikisi de null.
export class ApiError extends Error {
  constructor(status, message, code = null, details = null) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
    this.details = details;
  }
}

async function toApiError(response) {
  let body = null;
  try {
    body = JSON.parse(await response.text());
  } catch {
    // JSON olmayan gövde
  }
  if (body === null || typeof body !== 'object') return new ApiError(response.status, `HTTP ${response.status}`);
  const { code = null, message, ...details } = body;
  delete details.status;
  delete details.error;
  return new ApiError(response.status, message ?? `HTTP ${response.status}`, code,
    Object.keys(details).length > 0 ? details : null);
}

async function request(path, options = {}) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), TIMEOUT_MS);

  try {
    const response = await fetch(apiUrl(path), { ...options, signal: controller.signal });
    if (!response.ok) {
      throw await toApiError(response);
    }
    // 202/204 gibi cevaplarda gövde boş olabilir
    const text = await response.text();
    return text ? JSON.parse(text) : null;
  } finally {
    clearTimeout(timer);
  }
}

// headers: ör. analist panelinin X-Admin-Token başlığı
export function get(path, { headers } = {}) {
  return request(path, headers ? { headers } : {});
}

// keepalive: sayfa kapanırken bile isteğin tamamlanması için (gövde ≤ 64 KB olmalı)
export function post(path, body, { keepalive = false } = {}) {
  return request(path, {
    method: 'POST',
    headers: body === undefined ? undefined : { 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
    keepalive,
  });
}
