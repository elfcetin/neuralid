import { vi } from 'vitest';

export const DESCRIPTION = 'Sunucudan gelen açıklama';

// fetch düzeyinde küçük NeuralBank sunucusu: ekran testleri gerçek istemciyi (bankApi, apiClient)
// kullanır. Yalnızca mutlu yol ve yanlış şifre; kurallar backend testlerinde.
// assessment: segment sonu cevabına eklenecek alanlar ({ action, risk })
// transferStatus: /transfer cevabı; riskStatus: GET …/risk cevabı (yoksa 404)
// verify(body, deneme no): /step-up/verify cevabı [status, json]
export function installFakeServer({ password, assessment = { action: 'ALLOW', risk: null }, transferStatus = 'COMPLETED', riskStatus = null, verify }) {
  const requests = []; // { method, path, body, keepalive }
  let segments = 0;
  let challenges = 0;
  let verifications = 0;
  const segment = (name) => ({ sessionId: `${name}-${++segments}`, segment: name, startedAt: '2026-12-16T10:00:00Z' });

  function respond(path, body) {
    if (path === '/api/v1/auth/login') {
      return body.password === password
        ? [201, { bankSessionId: 'b1', loginSegment: segment('LOGIN') }]
        : [401, { status: 401, error: 'Unauthorized', code: 'INVALID_CREDENTIALS', message: 'x' }];
    }
    if (path === '/api/v1/auth/register') return [201, { participantId: 'p1', username: body.username }];
    if (path === '/api/v1/logs/sync') return [202];
    if (path === '/api/v1/bank/instructions') return [200, { transfer: { description: DESCRIPTION } }];
    if (path === '/api/v1/bank-sessions/b1/segments') return [201, segment(body.segment)];
    if (path.endsWith('/complete')) {
      return [200, { profileStatus: 'ENROLLING', enrolledCount: 1, requiredSessions: 3, ...assessment }];
    }
    if (path === '/api/v1/bank-sessions/b1/transfer') return [200, { transferStatus, ...assessment }];
    if (path === '/api/v1/bank-sessions/b1/step-up') {
      return [201, { challengeId: `c${++challenges}`, simulatedCode: '482913', expiresAt: '2026-12-16T10:03:00Z' }];
    }
    if (path === '/api/v1/bank-sessions/b1/step-up/verify') return verify(body, ++verifications);
    if (path === '/api/v1/bank-sessions/b1/risk' && riskStatus) return [200, riskStatus];
    if (path === '/api/v1/bank-sessions/b1/end') return [204];
    return [404, { status: 404, error: 'Not Found', message: path }];
  }

  vi.stubGlobal('fetch', vi.fn(async (path, { method = 'GET', body, keepalive = false } = {}) => {
    const parsed = body === undefined ? undefined : JSON.parse(body);
    requests.push({ method, path, body: parsed, keepalive });
    const [status, json] = respond(path, parsed);
    return new Response(json === undefined ? null : JSON.stringify(json), { status });
  }));

  return {
    requests,
    paths: () => requests.map((r) => r.path),
    syncs: () => requests.filter((r) => r.path === '/api/v1/logs/sync').map((r) => r.body),
  };
}
