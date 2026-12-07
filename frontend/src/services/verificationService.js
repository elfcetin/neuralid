import { ApiError, get } from './apiClient.js';

export const POLL_MAX_ATTEMPTS = 10;
export const POLL_INTERVAL_MS = 1000;

// Oturumun doğrulama sonucu. Henüz işlenmediyse (404) null döner.
// 200: { status: ENROLLING|ACCEPTED|REJECTED, enrolledCount, requiredSessions, score, threshold }
export async function getVerification(sessionId) {
  try {
    return await get(`/api/v1/sessions/${sessionId}/verification`);
  } catch (err) {
    if (err instanceof ApiError && err.status === 404) return null;
    throw err;
  }
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

// Extraction submit'ten sonra async çalıştığı için sonuç birkaç saniye gecikebilir.
// En fazla maxAttempts kez, intervalMs arayla sorgular. Geçici hatalar (ağ, 5xx) da bir
// deneme sayılır. Sonuç: cevap nesnesi; gelmediyse ya da iptal edildiyse null.
export async function pollVerification(
  sessionId,
  {
    maxAttempts = POLL_MAX_ATTEMPTS,
    intervalMs = POLL_INTERVAL_MS,
    isCancelled = () => false,
    fetchOnce = getVerification,
    wait = sleep,
  } = {}
) {
  for (let attempt = 1; attempt <= maxAttempts; attempt++) {
    if (isCancelled()) return null;
    try {
      const result = await fetchOnce(sessionId);
      if (result) return result;
    } catch (err) {
      console.warn('[verification] sorgu başarısız', sessionId, err);
    }
    if (attempt < maxAttempts) await wait(intervalMs);
  }
  return null;
}
