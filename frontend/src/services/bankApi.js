// NeuralBank API istemcisi (docs/API.md). Ekranlar sunucuyla yalnızca buradan konuşur.
// Hatalar ApiError olarak fırlatılır; err.code API.md'deki koddur.
import { ApiError, get, post } from './apiClient.js';

const V1 = '/api/v1';
const bankSession = (id) => `${V1}/bank-sessions/${encodeURIComponent(id)}`;

// Özellik çıkarma hatası segmenti FAILED yapar ama akışı kesmez (API.md): ALLOW gibi devam edilir
async function allowOnExtractionFailure(request, result) {
  try {
    return await request;
  } catch (err) {
    if (err instanceof ApiError && err.code === 'EXTRACTION_FAILED') {
      console.warn('[bankApi] segment işlenemedi, akış sürüyor', err);
      return { ...result, action: 'ALLOW', risk: null };
    }
    throw err;
  }
}

export function register({ username, password, actorCode, consentGiven }) {
  return post(`${V1}/auth/register`, { username, password, actorCode, consentGiven });
}

export function login({ username, password, actorCode, consentGiven, mode }) {
  return post(`${V1}/auth/login`, { username, password, actorCode, consentGiven, mode });
}

export function startSegment(bankSessionId, segment) {
  return post(`${bankSession(bankSessionId)}/segments`, { segment });
}

export function completeSegment(bankSessionId, sessionId) {
  return allowOnExtractionFailure(
    post(`${bankSession(bankSessionId)}/segments/${encodeURIComponent(sessionId)}/complete`), {});
}

// Form içeriği sunucuya gitmez; yalnızca TRANSFER segmenti kapanır
export function submitTransfer(bankSessionId, { sessionId }) {
  return allowOnExtractionFailure(
    post(`${bankSession(bankSessionId)}/transfer`, { sessionId }), { transferStatus: 'COMPLETED' });
}

export function startStepUp(bankSessionId) {
  return post(`${bankSession(bankSessionId)}/step-up`);
}

export function verifyStepUp(bankSessionId, { challengeId, code }) {
  return post(`${bankSession(bankSessionId)}/step-up/verify`, { challengeId, code });
}

// Demo göstergesi ve karar paneli; COLLECTION oturumunda 404
export function getRisk(bankSessionId) {
  return get(`${bankSession(bankSessionId)}/risk`);
}

// keepalive: sekme kapanırken de ulaşsın
export function endBankSession(bankSessionId) {
  return post(`${bankSession(bankSessionId)}/end`, undefined, { keepalive: true });
}

export function getInstructions() {
  return get(`${V1}/bank/instructions`);
}

// body: { sessionID, events }
export function syncEvents(body, options) {
  return post(`${V1}/logs/sync`, body, options);
}
