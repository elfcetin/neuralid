// Çalıştırma: npm test
// Mock'un docs/API.md'deki davranışı: gerçek istemci aynı sözleşmeyi karşılamalı.
import { afterEach, beforeEach, test, vi } from 'vitest';
import assert from 'node:assert/strict';
import { ApiError } from './apiClient.js';
import * as api from './bankApi.mock.js';

beforeEach(() => {
  api.resetMock();
  api.configureMock({ delayMs: 0, scenario: 'ok' });
});

afterEach(() => vi.restoreAllMocks());

async function rejectsWith(promise, status, code) {
  await assert.rejects(promise, (err) => {
    assert.ok(err instanceof ApiError);
    assert.equal(err.status, status);
    assert.equal(err.code, code);
    return true;
  });
}

async function registered(username = 'P07', password = 'demo-sifre-1') {
  await api.register({ username, password, actorCode: username, consentGiven: true });
  return { username, password };
}

async function loggedIn(mode, { actorCode = 'P07' } = {}) {
  await registered();
  return api.login({ username: 'P07', password: 'demo-sifre-1', actorCode, consentGiven: true, mode });
}

// Giriş → ana sayfa → transfer segmentine kadar
async function toTransfer(mode) {
  const { bankSessionId, loginSegment } = await loggedIn(mode);
  await api.completeSegment(bankSessionId, loginSegment.sessionId);
  const dashboard = await api.startSegment(bankSessionId, 'DASHBOARD');
  await api.completeSegment(bankSessionId, dashboard.sessionId);
  const transfer = await api.startSegment(bankSessionId, 'TRANSFER');
  return { bankSessionId, transfer };
}

test('kayıt: kullanıcı adı normalize edilir, aynı hesap ikinci kez açılamaz', async () => {
  const result = await api.register({ username: 'p07', password: 'demo-sifre-1', actorCode: 'P07', consentGiven: true });
  assert.equal(result.username, 'P07');
  await rejectsWith(api.register({ username: 'P07', password: 'demo-sifre-2', actorCode: 'P07', consentGiven: true }), 409, 'USERNAME_TAKEN');
});

test('kayıt hataları: onay, kısa şifre, başkası adına kayıt', async () => {
  await rejectsWith(api.register({ username: 'P07', password: 'demo-sifre-1', actorCode: 'P07', consentGiven: false }), 400, 'CONSENT_REQUIRED');
  await rejectsWith(api.register({ username: 'P07', password: '12345', actorCode: 'P07', consentGiven: true }), 400, 'VALIDATION');
  await rejectsWith(api.register({ username: 'P07', password: 'demo-sifre-1', actorCode: 'P12', consentGiven: true }), 403, 'ACTOR_MISMATCH');
});

test('giriş: yanlış şifre ve olmayan kullanıcı aynı 401', async () => {
  await registered();
  await rejectsWith(api.login({ username: 'P07', password: 'yanlis', actorCode: 'P07', consentGiven: true, mode: 'COLLECTION' }), 401, 'INVALID_CREDENTIALS');
  await rejectsWith(api.login({ username: 'P99', password: 'demo-sifre-1', actorCode: 'P07', consentGiven: true, mode: 'COLLECTION' }), 401, 'INVALID_CREDENTIALS');
});

test('giriş: onay yoksa istek reddedilir', async () => {
  await registered();
  for (const consentGiven of [false, undefined]) {
    await rejectsWith(api.login({ username: 'P07', password: 'demo-sifre-1', actorCode: 'P07', consentGiven, mode: 'COLLECTION' }), 400, 'CONSENT_REQUIRED');
  }
});

test('giriş LOGIN segmentini açar; başkası da (saldırgan) şifreyle girebilir', async () => {
  const own = await loggedIn('COLLECTION');
  assert.equal(own.loginSegment.segment, 'LOGIN');
  assert.ok(own.bankSessionId);
  const attacker = await api.login({ username: 'P07', password: 'demo-sifre-1', actorCode: 'P12', consentGiven: true, mode: 'COLLECTION' });
  assert.notEqual(attacker.bankSessionId, own.bankSessionId);
});

test('segment sırası zorunlu ve her segment bir kez', async () => {
  const { bankSessionId, loginSegment } = await loggedIn('COLLECTION');
  await rejectsWith(api.startSegment(bankSessionId, 'TRANSFER'), 409, 'SEGMENT_OUT_OF_ORDER');
  await rejectsWith(api.startSegment(bankSessionId, 'LOGIN'), 400, 'VALIDATION');
  await api.completeSegment(bankSessionId, loginSegment.sessionId);
  await rejectsWith(api.completeSegment(bankSessionId, loginSegment.sessionId), 409, 'SEGMENT_NOT_ACTIVE');
  await api.startSegment(bankSessionId, 'DASHBOARD');
  await rejectsWith(api.startSegment(bankSessionId, 'DASHBOARD'), 409, 'SEGMENT_OUT_OF_ORDER');
  await rejectsWith(api.startSegment('yok', 'DASHBOARD'), 404, 'BANK_SESSION_NOT_FOUND');
});

test('veri toplama: risk yüksek olsa da action ALLOW, risk null, transfer COMPLETED', async () => {
  api.configureMock({ scenario: 'block' });
  const { bankSessionId, transfer } = await toTransfer('COLLECTION');
  const result = await api.submitTransfer(bankSessionId, { sessionId: transfer.sessionId });
  assert.deepEqual(result, { transferStatus: 'COMPLETED', action: 'ALLOW', risk: null });
  await rejectsWith(api.startStepUp(bankSessionId), 409, 'DEMO_ONLY');
  await rejectsWith(api.getRisk(bankSessionId), 404, 'RISK_NOT_AVAILABLE');
});

test('veri toplama: ilk 3 girişte profil ENROLLING, sonra SCORED', async () => {
  await registered();
  const statuses = [];
  for (let i = 0; i < 4; i++) {
    const { bankSessionId, loginSegment } = await api.login({ username: 'P07', password: 'demo-sifre-1', actorCode: 'P07', consentGiven: true, mode: 'COLLECTION' });
    const r = await api.completeSegment(bankSessionId, loginSegment.sessionId);
    statuses.push([r.profileStatus, r.enrolledCount, r.requiredSessions]);
  }
  assert.deepEqual(statuses, [['ENROLLING', 1, 3], ['ENROLLING', 2, 3], ['ENROLLING', 3, 3], ['SCORED', 3, 3]]);
});

test('demo, düşük risk: transfer COMPLETED, risk skoru döner', async () => {
  const { bankSessionId, transfer } = await toTransfer('DEMO');
  const result = await api.submitTransfer(bankSessionId, { sessionId: transfer.sessionId });
  assert.equal(result.transferStatus, 'COMPLETED');
  assert.equal(result.action, 'ALLOW');
  assert.equal(result.risk.score, 210);
  assert.deepEqual(result.risk.reasons, []);
});

test('demo, block senaryosu: transfer BLOCKED, nedenler döner, oturum kapanır', async () => {
  api.configureMock({ scenario: 'block' });
  const { bankSessionId, transfer } = await toTransfer('DEMO');
  const result = await api.submitTransfer(bankSessionId, { sessionId: transfer.sessionId });
  assert.equal(result.transferStatus, 'BLOCKED');
  assert.equal(result.action, 'BLOCK');
  assert.ok(result.risk.reasons.some((r) => r.kind === 'RULE'));
  await rejectsWith(api.startStepUp(bankSessionId), 409, 'BANK_SESSION_CLOSED');
});

test('demo, stepup senaryosu: doğru kod transferi tamamlar', async () => {
  api.configureMock({ scenario: 'stepup' });
  const { bankSessionId, transfer } = await toTransfer('DEMO');
  const result = await api.submitTransfer(bankSessionId, { sessionId: transfer.sessionId });
  assert.equal(result.transferStatus, 'PENDING_STEP_UP');
  const challenge = await api.startStepUp(bankSessionId);
  assert.match(challenge.simulatedCode, /^\d{6}$/);
  const verified = await api.verifyStepUp(bankSessionId, { challengeId: challenge.challengeId, code: challenge.simulatedCode });
  assert.deepEqual(verified, { verified: true, transferStatus: 'COMPLETED' });
});

test('demo: yanlış kod kalan hakkı söyler, üçüncüde 429 ve transfer BLOCKED', async () => {
  api.configureMock({ scenario: 'stepup' });
  const { bankSessionId, transfer } = await toTransfer('DEMO');
  await api.submitTransfer(bankSessionId, { sessionId: transfer.sessionId });
  const { challengeId, simulatedCode } = await api.startStepUp(bankSessionId);
  const wrong = simulatedCode === '000000' ? '111111' : '000000';

  for (const left of [2, 1]) {
    await assert.rejects(api.verifyStepUp(bankSessionId, { challengeId, code: wrong }), (err) => {
      assert.equal(err.code, 'WRONG_CODE');
      assert.equal(err.status, 422);
      assert.deepEqual(err.details, { attemptsLeft: left });
      return true;
    });
  }
  await rejectsWith(api.verifyStepUp(bankSessionId, { challengeId, code: wrong }), 429, 'TOO_MANY_ATTEMPTS');
  await rejectsWith(api.verifyStepUp(bankSessionId, { challengeId, code: simulatedCode }), 409, 'BANK_SESSION_CLOSED');
});

test('demo: süresi dolan kod 410', async () => {
  api.configureMock({ scenario: 'stepup' });
  const { bankSessionId, transfer } = await toTransfer('DEMO');
  await api.submitTransfer(bankSessionId, { sessionId: transfer.sessionId });
  const { challengeId, simulatedCode } = await api.startStepUp(bankSessionId);
  vi.spyOn(Date, 'now').mockReturnValue(Date.parse('2999-01-01T00:00:00Z'));
  await rejectsWith(api.verifyStepUp(bankSessionId, { challengeId, code: simulatedCode }), 410, 'CHALLENGE_EXPIRED');
});

test('end: açık segment bırakılır, tekrar çağrı sorun değil', async () => {
  const { bankSessionId } = await loggedIn('COLLECTION');
  await api.endBankSession(bankSessionId);
  await api.endBankSession(bankSessionId);
  await rejectsWith(api.startSegment(bankSessionId, 'DASHBOARD'), 409, 'BANK_SESSION_CLOSED');
});

test('dönen risk nesnesini değiştirmek mock durumunu bozmaz', async () => {
  api.configureMock({ scenario: 'block' });
  const { bankSessionId, transfer } = await toTransfer('DEMO');
  const result = await api.submitTransfer(bankSessionId, { sessionId: transfer.sessionId });
  result.risk.reasons.length = 0;
  const again = await api.getRisk(bankSessionId);
  assert.ok(again.reasons.length > 0);
});
