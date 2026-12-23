// Oturum API istemcisi (docs/API.md). Ekranlar sunucuyla yalnızca buradan konuşur.
// Hatalar ApiError olarak fırlatılır; err.code API.md'deki koddur.
import { ApiError, get, post } from './apiClient.js';

const V1 = '/api/v1';
const bankSession = (id) => `${V1}/bank-sessions/${encodeURIComponent(id)}`;

// Özellik çıkarma hatası segmenti FAILED yapar ama akışı kesmez (API.md): ALLOW gibi devam edilir.
// Sıradaki test istemcide giriş cevabındaki listeden bilinir.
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

// language: testlerin içerik dili ("tr" / "en"); hesapla birlikte sabitlenir (arayüz dilinden gelir)
export function register({ username, password, actorCode, consentGiven, language = 'tr' }) {
  return post(`${V1}/auth/register`, { username, password, actorCode, consentGiven, language });
}

// skipStroop: onay ekranında renk görme güçlüğü bildirildi; sunucu Stroop'u oturumun sırasından çıkarır
export function login({ username, password, actorCode, consentGiven, mode, skipStroop = false }) {
  return post(`${V1}/auth/login`, { username, password, actorCode, consentGiven, mode, skipStroop });
}

export function startSegment(bankSessionId, segment) {
  return post(`${bankSession(bankSessionId)}/segments`, { segment });
}

export function completeSegment(bankSessionId, sessionId) {
  return allowOnExtractionFailure(
    post(`${bankSession(bankSessionId)}/segments/${encodeURIComponent(sessionId)}/complete`), {});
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

// "Bitir": sıradaki tüm segmentler kapandıysa oturum COMPLETED; tekrar çağrı sorun değil
export function finishSession(bankSessionId) {
  return post(`${bankSession(bankSessionId)}/finish`);
}

// keepalive: sekme kapanırken de ulaşsın
export function endBankSession(bankSessionId) {
  return post(`${bankSession(bankSessionId)}/end`, undefined, { keepalive: true });
}

// body: { sessionID, events }
export function syncEvents(body, options) {
  return post(`${V1}/logs/sync`, body, options);
}
