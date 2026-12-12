import { vi } from 'vitest';

export const DESCRIPTION = 'Sunucudan gelen açıklama';

// fetch düzeyinde küçük NeuralBank sunucusu: ekran testleri gerçek istemciyi (bankApi, apiClient)
// kullanır. Yalnızca mutlu yol ve yanlış şifre; kurallar backend testlerinde.
// assessment: segment sonu cevabına eklenecek alanlar ({ action, risk })
export function installFakeServer({ password, assessment = { action: 'ALLOW', risk: null } }) {
  const requests = []; // { method, path, body, keepalive }
  let segments = 0;
  const segment = (name) => ({ sessionId: `${name}-${++segments}`, segment: name, startedAt: '2026-12-16T10:00:00Z' });

  function respond(path, body) {
    if (path === '/api/v1/auth/login') {
      return body.password === password
        ? [201, { bankSessionId: 'b1', loginSegment: segment('LOGIN') }]
        : [401, { status: 401, error: 'Unauthorized', code: 'INVALID_CREDENTIALS', message: 'x' }];
    }
    if (path === '/api/v1/logs/sync') return [202];
    if (path === '/api/v1/bank/instructions') return [200, { transfer: { description: DESCRIPTION } }];
    if (path === '/api/v1/bank-sessions/b1/segments') return [201, segment(body.segment)];
    if (path.endsWith('/complete')) {
      return [200, { profileStatus: 'ENROLLING', enrolledCount: 1, requiredSessions: 3, ...assessment }];
    }
    if (path === '/api/v1/bank-sessions/b1/transfer') return [200, { transferStatus: 'COMPLETED', ...assessment }];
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
