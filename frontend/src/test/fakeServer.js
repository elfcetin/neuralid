import { vi } from 'vitest';

// fetch düzeyinde küçük oturum sunucusu: ekran testleri gerçek istemciyi (bankApi, apiClient)
// kullanır. Yalnızca mutlu yol ve yanlış şifre; kurallar backend testlerinde.
// tests: giriş cevabındaki test listesi; stepUpEnabled: sunucuda SMS açık mı
// assessment: segment sonu cevabına eklenecek alanlar ({ action, risk }); fonksiyon da olabilir (segment adı → alanlar)
// riskStatus: GET …/risk cevabı (yoksa 404)
// verify(body, deneme no): /step-up/verify cevabı [status, json]
// legacyLogin: giriş cevabı eski (NeuralBank) backend'inki gibi tests/stepUpEnabled taşımaz
// finish: /finish cevabı [status, json] (yoksa sıradaki segmentler kapandıysa 200, değilse 409)
// contents: segment adı → segment açılış cevabındaki content (ör. PARAGRAPH'ın paragrafı)
export function installFakeServer({
  password, tests = [], stepUpEnabled = false, assessment = { action: 'ALLOW', risk: null }, riskStatus = null, verify,
  legacyLogin = false, finish, contents = {},
}) {
  const requests = []; // { method, path, body, keepalive }
  let segments = 0;
  let challenges = 0;
  let verifications = 0;
  let completed = 0;
  const segment = (name) => ({
    sessionId: `${name}-${++segments}`, segment: name, startedAt: '2026-12-16T10:00:00Z', content: contents[name] ?? null,
  });
  const order = ['LOGIN', ...tests];

  function respond(path, body) {
    if (path === '/api/v1/auth/login') {
      return body.password === password
        ? [201, legacyLogin
          ? { bankSessionId: 'b1', loginSegment: segment('LOGIN') }
          : { bankSessionId: 'b1', loginSegment: segment('LOGIN'), tests, stepUpEnabled }]
        : [401, { status: 401, error: 'Unauthorized', code: 'INVALID_CREDENTIALS', message: 'x' }];
    }
    if (path === '/api/v1/auth/register') return [201, { participantId: 'p1', username: body.username }];
    if (path === '/api/v1/logs/sync') return [202];
    if (path === '/api/v1/bank-sessions/b1/segments') return [201, segment(body.segment)];
    if (path.endsWith('/complete')) {
      const name = order[completed];
      completed += 1;
      const next = order[completed] ?? null;
      const extra = typeof assessment === 'function' ? assessment(name) : assessment;
      return [200, {
        segment: name, profileStatus: 'ENROLLING', enrolledCount: 1, requiredSessions: 5,
        nextSegment: next, sessionCompleted: next === null, ...extra,
      }];
    }
    if (path === '/api/v1/bank-sessions/b1/step-up') {
      return [201, { challengeId: `c${++challenges}`, simulatedCode: '482913', expiresAt: '2026-12-16T10:03:00Z' }];
    }
    if (path === '/api/v1/bank-sessions/b1/step-up/verify') return verify(body, ++verifications);
    if (path === '/api/v1/bank-sessions/b1/risk' && riskStatus) return [200, riskStatus];
    if (path === '/api/v1/bank-sessions/b1/end') return [204];
    if (path === '/api/v1/bank-sessions/b1/finish') {
      if (finish) return finish;
      return completed >= order.length
        ? [200, { status: 'COMPLETED' }]
        : [409, { status: 409, error: 'Conflict', code: 'SESSION_NOT_FINISHED', message: 'x' }];
    }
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
