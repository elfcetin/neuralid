// Analist paneli istemcisi (docs/API.md, "Analist"). Her istek X-Admin-Token başlığıyla gider;
// yanlış token 401 ADMIN_TOKEN_INVALID.
import { get } from './apiClient.js';

const ADMIN = '/api/v1/admin';
const auth = (token) => ({ headers: { 'X-Admin-Token': token } });

// filters: { source (REAL|SYNTHETIC), genuine, mode, action, before, limit }; boş değerler gönderilmez
export function listSessions(token, filters = {}) {
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries(filters)) {
    if (value !== undefined && value !== null && value !== '') query.set(key, String(value));
  }
  const qs = query.toString();
  return get(`${ADMIN}/sessions${qs ? `?${qs}` : ''}`, auth(token));
}

export function getSession(token, bankSessionId) {
  return get(`${ADMIN}/sessions/${encodeURIComponent(bankSessionId)}`, auth(token));
}

export function getRiskConfig(token) {
  return get(`${ADMIN}/risk-config`, auth(token));
}
