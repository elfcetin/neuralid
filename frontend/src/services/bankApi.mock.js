// NeuralBank API'sinin bellek içi sahtesi. İmzalar, cevaplar ve hata kodları docs/API.md ile aynı;
// 5. adımda bankApi.js bunun yerine gerçek istemciyi dışa aktaracak, arayüz değişmeyecek.
//
// Mock'a özgü: ?mock=ok|stepup|block (yalnızca DEMO modunda anlamlı) sahte risk senaryosunu seçer.
// Hesaplar yalnızca bellekte tutulur; sayfa yenilenince sıfırlanır. Gerçek sunucu şifreyi
// bcrypt hash olarak saklar; burada düz tutulması yalnızca bu sahte servise özgü.
import { ApiError } from './apiClient.js';
import { isValidParticipantCode, normalizeParticipantCode, participantUserId } from './participantId.js';

export const IS_MOCK = true;

const SEGMENT_ORDER = ['LOGIN', 'DASHBOARD', 'TRANSFER'];
const MODES = ['COLLECTION', 'DEMO'];
const REQUIRED_SESSIONS = 3;
const STEP_UP_AT = 500;
const BLOCK_AT = 800;
const MAX_STEP_UP_ATTEMPTS = 3;
const STEP_UP_TTL_MS = 5 * 60 * 1000;

// Segment sonu sahte risk skorları (0–1000), senaryoya göre
const SCENARIO_RISK = Object.freeze({
  ok: { LOGIN: 140, DASHBOARD: 180, TRANSFER: 210 },
  stepup: { LOGIN: 180, DASHBOARD: 240, TRANSFER: 620 },
  block: { LOGIN: 300, DASHBOARD: 450, TRANSFER: 860 },
});

// Risk STEP_UP eşiğini geçtiğinde gösterilen örnek nedenler
const SAMPLE_REASONS = Object.freeze({
  LOGIN: [
    {
      kind: 'FEATURE', feature: 'pwd_flightMeanMs', label: 'Şifre yazma ritmi',
      contribution: 6.8, value: 212, profileMean: 118,
      text: 'Şifre tuşları arası süre profilden 6.8 MAD uzak (212 ms, profil 118 ms)',
    },
  ],
  DASHBOARD: [
    {
      kind: 'FEATURE', feature: 'mouseSpeedMean', label: 'Fare hızı',
      contribution: 4.1, value: 0.92, profileMean: 0.48,
      text: 'Fare hızı profilden 4.1 MAD uzak',
    },
  ],
  TRANSFER: [
    {
      kind: 'FEATURE', feature: 'iban_flightMeanMs', label: 'IBAN yazma ritmi',
      contribution: 7.4, value: 305, profileMean: 164,
      text: 'IBAN rakamları arası süre profilden 7.4 MAD uzak (305 ms, profil 164 ms)',
    },
    {
      kind: 'RULE', rule: 'PASTE_IBAN', points: 150,
      text: 'IBAN alanına yapıştırma yapıldı',
    },
  ],
});

let config = { scenario: scenarioFromUrl(), delayMs: 250 };
let db = emptyDb();

function emptyDb() {
  return { accounts: new Map(), sessions: new Map(), challenges: new Map() };
}

function scenarioFromUrl() {
  if (typeof window === 'undefined') return 'ok';
  const value = new URLSearchParams(window.location.search).get('mock');
  return value in SCENARIO_RISK ? value : 'ok';
}

// Testler için: gecikme ve senaryo
export function configureMock(options) {
  config = { ...config, ...options };
}

export function resetMock() {
  db = emptyDb();
}

const STATUS_TEXT = {
  400: 'Bad Request', 401: 'Unauthorized', 403: 'Forbidden', 404: 'Not Found', 409: 'Conflict',
  410: 'Gone', 422: 'Unprocessable Entity', 429: 'Too Many Requests',
};

function fail(status, code, message, details = null) {
  throw new ApiError(status, message ?? STATUS_TEXT[status], code, details);
}

function delay() {
  return config.delayMs > 0 ? new Promise((resolve) => setTimeout(resolve, config.delayMs)) : Promise.resolve();
}

// Çağıran, dönen nesneyi değiştirse de mock durumu etkilenmesin
function copy(value) {
  return value == null ? value : structuredClone(value);
}

function requireSession(bankSessionId) {
  const session = db.sessions.get(bankSessionId);
  if (!session) fail(404, 'BANK_SESSION_NOT_FOUND', 'Bank session not found');
  return session;
}

function requireActive(session) {
  if (session.status !== 'ACTIVE') fail(409, 'BANK_SESSION_CLOSED', `Bank session is ${session.status}`);
}

function openSegment(session, segment) {
  const sessionId = crypto.randomUUID();
  const created = { sessionId, segment, status: 'ACTIVE', startedAt: new Date().toISOString() };
  session.segments.set(sessionId, created);
  return { sessionId, segment, startedAt: created.startedAt };
}

function requireActiveSegment(session, sessionId) {
  const segment = session.segments.get(sessionId);
  if (!segment) fail(404, 'SEGMENT_NOT_FOUND', 'Segment not found');
  if (segment.status !== 'ACTIVE') fail(409, 'SEGMENT_NOT_ACTIVE', 'Segment is not active');
  return segment;
}

function actionFor(score) {
  if (score >= BLOCK_AT) return 'BLOCK';
  if (score >= STEP_UP_AT) return 'STEP_UP';
  return 'ALLOW';
}

// Segmenti kapatıp riski hesaplar. COLLECTION: karar yalnızca "kaydedilir", istemciye ALLOW döner.
function assess(session, segment) {
  segment.status = 'COMPLETED';
  const score = SCENARIO_RISK[config.scenario][segment.segment];
  let action = actionFor(score);
  // SMS bir kez geçildiyse sonraki STEP_UP kararları ALLOW sayılır; BLOCK yine uygulanır
  if (action === 'STEP_UP' && session.stepUpPassed) action = 'ALLOW';
  const risk = {
    score,
    segmentScore: Math.round((score / 1000) * 6 * 10) / 10,
    reasons: score >= STEP_UP_AT ? copy(SAMPLE_REASONS[segment.segment]) : [],
  };
  session.lastRisk = copy({ ...risk, action });

  const demo = session.mode === 'DEMO';
  const account = db.accounts.get(session.accountId);
  const enrolling = !demo && account.logins <= REQUIRED_SESSIONS;
  return {
    segment: segment.segment,
    profileStatus: enrolling ? 'ENROLLING' : 'SCORED',
    enrolledCount: Math.min(account.logins, REQUIRED_SESSIONS),
    requiredSessions: REQUIRED_SESSIONS,
    action: demo ? action : 'ALLOW',
    risk: demo ? risk : null,
  };
}

// POST /auth/register
export async function register({ username, password, actorCode, consentGiven }) {
  await delay();
  if (consentGiven !== true) fail(400, 'CONSENT_REQUIRED', 'consentGiven must be true');
  if (!isValidParticipantCode(username) || typeof password !== 'string'
      || password.length < 6 || password.length > 64) {
    fail(400, 'VALIDATION', 'Invalid username or password');
  }
  const name = normalizeParticipantCode(username);
  if (normalizeParticipantCode(actorCode) !== name) {
    fail(403, 'ACTOR_MISMATCH', 'Only the account owner can register');
  }
  const participantId = participantUserId(name);
  if (db.accounts.has(participantId)) fail(409, 'USERNAME_TAKEN', 'Account already exists');
  db.accounts.set(participantId, { password, logins: 0 });
  return { participantId, username: name };
}

// POST /auth/login
export async function login({ username, password, actorCode, consentGiven, mode }) {
  await delay();
  if (consentGiven !== true) fail(400, 'CONSENT_REQUIRED', 'consentGiven must be true');
  if (!MODES.includes(mode) || !isValidParticipantCode(actorCode) || typeof password !== 'string') {
    fail(400, 'VALIDATION', 'Invalid login request');
  }
  const account = isValidParticipantCode(username) ? db.accounts.get(participantUserId(username)) : null;
  if (!account || account.password !== password) {
    fail(401, 'INVALID_CREDENTIALS', 'Invalid username or password');
  }
  account.logins += 1;
  const bankSessionId = crypto.randomUUID();
  const session = {
    bankSessionId,
    accountId: participantUserId(username),
    actorId: participantUserId(actorCode),
    mode,
    status: 'ACTIVE',
    segments: new Map(),
    stepUpPassed: false,
    transferStatus: null,
    lastRisk: null,
  };
  db.sessions.set(bankSessionId, session);
  const loginSegment = openSegment(session, 'LOGIN');
  return { bankSessionId, loginSegment };
}

// POST /bank-sessions/{id}/segments
export async function startSegment(bankSessionId, segment) {
  await delay();
  const session = requireSession(bankSessionId);
  requireActive(session);
  if (segment !== 'DASHBOARD' && segment !== 'TRANSFER') fail(400, 'VALIDATION', 'Unknown segment');
  const expected = SEGMENT_ORDER[session.segments.size];
  if (segment !== expected) fail(409, 'SEGMENT_OUT_OF_ORDER', `Expected ${expected ?? 'no segment'}`);
  return openSegment(session, segment);
}

// POST /bank-sessions/{id}/segments/{sessionId}/complete (TRANSFER için submitTransfer)
export async function completeSegment(bankSessionId, sessionId) {
  await delay();
  const session = requireSession(bankSessionId);
  const segment = requireActiveSegment(session, sessionId);
  if (segment.segment === 'TRANSFER') fail(400, 'VALIDATION', 'TRANSFER is closed with /transfer');
  return assess(session, segment);
}

// POST /bank-sessions/{id}/transfer. Form içeriği sunucuya gitmez; yalnızca segment kapanır.
export async function submitTransfer(bankSessionId, { sessionId }) {
  await delay();
  const session = requireSession(bankSessionId);
  requireActive(session);
  const segment = requireActiveSegment(session, sessionId);
  if (segment.segment !== 'TRANSFER') fail(409, 'SEGMENT_OUT_OF_ORDER', 'Not a TRANSFER segment');
  const result = assess(session, segment);
  const transferStatus = {
    ALLOW: 'COMPLETED', STEP_UP: 'PENDING_STEP_UP', BLOCK: 'BLOCKED',
  }[result.action];
  session.transferStatus = transferStatus;
  if (transferStatus === 'COMPLETED') session.status = 'COMPLETED';
  if (transferStatus === 'BLOCKED') session.status = 'BLOCKED';
  return { transferStatus, action: result.action, risk: result.risk };
}

function requireDemo(session) {
  if (session.mode !== 'DEMO') fail(409, 'DEMO_ONLY', 'Step-up is only available in demo mode');
}

// POST /bank-sessions/{id}/step-up
export async function startStepUp(bankSessionId) {
  await delay();
  const session = requireSession(bankSessionId);
  requireDemo(session);
  requireActive(session);
  const challengeId = crypto.randomUUID();
  const code = String(Math.floor(Math.random() * 1_000_000)).padStart(6, '0');
  const expiresAt = new Date(Date.now() + STEP_UP_TTL_MS).toISOString();
  db.challenges.set(challengeId, { bankSessionId, code, attempts: 0, expiresAt, verified: false });
  return { challengeId, simulatedCode: code, expiresAt };
}

// POST /bank-sessions/{id}/step-up/verify
export async function verifyStepUp(bankSessionId, { challengeId, code }) {
  await delay();
  const session = requireSession(bankSessionId);
  requireDemo(session);
  requireActive(session);
  const challenge = db.challenges.get(challengeId);
  if (!challenge || challenge.bankSessionId !== bankSessionId || challenge.verified) {
    fail(404, 'CHALLENGE_NOT_FOUND', 'Challenge not found');
  }
  if (Date.parse(challenge.expiresAt) <= Date.now()) fail(410, 'CHALLENGE_EXPIRED', 'Challenge expired');
  if (String(code ?? '').trim() !== challenge.code) {
    challenge.attempts += 1;
    const attemptsLeft = MAX_STEP_UP_ATTEMPTS - challenge.attempts;
    if (attemptsLeft <= 0) {
      session.status = 'BLOCKED';
      if (session.transferStatus === 'PENDING_STEP_UP') session.transferStatus = 'BLOCKED';
      fail(429, 'TOO_MANY_ATTEMPTS', 'Too many wrong codes');
    }
    fail(422, 'WRONG_CODE', 'Wrong code', { attemptsLeft });
  }
  challenge.verified = true;
  session.stepUpPassed = true;
  if (session.transferStatus === 'PENDING_STEP_UP') {
    session.transferStatus = 'COMPLETED';
    session.status = 'COMPLETED';
  }
  return { verified: true, transferStatus: session.transferStatus };
}

// POST /bank-sessions/{id}/end: açık segmentler ABANDONED; tekrar çağrı sorun değil
export async function endBankSession(bankSessionId) {
  await delay();
  const session = requireSession(bankSessionId);
  for (const segment of session.segments.values()) {
    if (segment.status === 'ACTIVE') segment.status = 'ABANDONED';
  }
  if (session.status === 'ACTIVE') session.status = 'ABANDONED';
}

// GET /bank-sessions/{id}/risk (yalnızca DEMO)
export async function getRisk(bankSessionId) {
  await delay();
  const session = requireSession(bankSessionId);
  if (session.mode !== 'DEMO' || !session.lastRisk) fail(404, 'RISK_NOT_AVAILABLE', 'No risk available');
  return copy(session.lastRisk);
}

// POST /logs/sync. Gerçek istemcide keepalive seçeneği de iletilir;
// burada olaylar atılır, yalnızca segmentin açık olduğu kontrol edilir.
export async function syncEvents({ sessionID }) {
  const segment = [...db.sessions.values()].map((s) => s.segments.get(sessionID)).find(Boolean);
  if (!segment) fail(404, null, 'Session not found');
  if (segment.status !== 'ACTIVE') fail(409, null, 'Session is not active');
}
