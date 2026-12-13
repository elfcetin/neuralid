// Çalıştırma: npm test. İstek biçimi ve hata eşlemesi docs/API.md ile aynı olmalı.
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import { ApiError } from './apiClient.js';
import * as api from './bankApi.js';

function reply(status, body) {
  fetch.mockResolvedValueOnce(new Response(body === undefined ? null : JSON.stringify(body), { status }));
}

function lastRequest() {
  const [path, { method = 'GET', body, keepalive }] = fetch.mock.lastCall;
  return [method, path, body === undefined ? undefined : JSON.parse(body), Boolean(keepalive)];
}

beforeEach(() => vi.stubGlobal('fetch', vi.fn()));
afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

test('istekler API.md\'deki yol, yöntem ve gövdeyle gider', async () => {
  const account = { username: 'P07', password: 'demo-sifre-1', actorCode: 'P07', consentGiven: true };
  const cases = [
    [() => api.register(account), ['POST', '/api/v1/auth/register', account, false]],
    [() => api.login({ ...account, mode: 'DEMO' }), ['POST', '/api/v1/auth/login', { ...account, mode: 'DEMO' }, false]],
    [() => api.startSegment('b1', 'DASHBOARD'), ['POST', '/api/v1/bank-sessions/b1/segments', { segment: 'DASHBOARD' }, false]],
    [() => api.completeSegment('b1', 's1'), ['POST', '/api/v1/bank-sessions/b1/segments/s1/complete', undefined, false]],
    [() => api.submitTransfer('b1', { sessionId: 's3' }), ['POST', '/api/v1/bank-sessions/b1/transfer', { sessionId: 's3' }, false]],
    [() => api.startStepUp('b1'), ['POST', '/api/v1/bank-sessions/b1/step-up', undefined, false]],
    [() => api.verifyStepUp('b1', { challengeId: 'c1', code: '123456' }),
      ['POST', '/api/v1/bank-sessions/b1/step-up/verify', { challengeId: 'c1', code: '123456' }, false]],
    [() => api.getRisk('b1'), ['GET', '/api/v1/bank-sessions/b1/risk', undefined, false]],
    [() => api.getInstructions(), ['GET', '/api/v1/bank/instructions', undefined, false]],
    [() => api.syncEvents({ sessionID: 's1', events: [] }, { keepalive: true }),
      ['POST', '/api/v1/logs/sync', { sessionID: 's1', events: [] }, true]],
  ];
  for (const [call, expected] of cases) {
    reply(200, { ok: true });
    expect(await call()).toEqual({ ok: true });
    expect(lastRequest()).toEqual(expected);
  }

  reply(204);
  expect(await api.endBankSession('b1')).toBeNull();
  expect(lastRequest()).toEqual(['POST', '/api/v1/bank-sessions/b1/end', undefined, true]);
});

test('hata gövdesindeki code ve ek alanlar ApiError\'a taşınır', async () => {
  reply(401, { status: 401, error: 'Unauthorized', code: 'INVALID_CREDENTIALS', message: 'Invalid' });
  await expect(api.login({})).rejects.toMatchObject({ status: 401, code: 'INVALID_CREDENTIALS', message: 'Invalid', details: null });

  reply(422, { status: 422, error: 'Unprocessable', code: 'WRONG_CODE', message: 'Wrong', attemptsLeft: 2 });
  await expect(api.verifyStepUp('b1', {})).rejects.toMatchObject({ code: 'WRONG_CODE', details: { attemptsLeft: 2 } });

  fetch.mockResolvedValueOnce(new Response('<html>Bad gateway</html>', { status: 502 }));
  const err = await api.getInstructions().catch((e) => e);
  expect(err).toBeInstanceOf(ApiError);
  expect(err).toMatchObject({ status: 502, code: null });
});

test('EXTRACTION_FAILED akışı kesmez, diğer hatalar fırlatılır', async () => {
  vi.spyOn(console, 'warn').mockImplementation(() => {});
  const failed = { status: 500, error: 'x', code: 'EXTRACTION_FAILED', message: 'x' };
  reply(500, failed);
  expect(await api.completeSegment('b1', 's1')).toEqual({ action: 'ALLOW', risk: null });
  reply(500, failed);
  expect(await api.submitTransfer('b1', { sessionId: 's3' }))
    .toEqual({ transferStatus: 'COMPLETED', action: 'ALLOW', risk: null });
  reply(409, { status: 409, error: 'x', code: 'SEGMENT_NOT_ACTIVE', message: 'x' });
  await expect(api.completeSegment('b1', 's1')).rejects.toMatchObject({ code: 'SEGMENT_NOT_ACTIVE' });
});
