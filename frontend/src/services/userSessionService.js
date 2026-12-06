import { post } from './apiClient';

// userID katılımcı kodundan türetilir (participantId.js) ve App state'inde, yalnızca
// bellekte tutulur. localStorage'a yazılmaz: aynı bilgisayarı kullanan farklı kişiler
// aynı kimliği paylaşmasın.

// Backend'de yeni oturum açar, sessionID döner
export async function startTask(taskId, userId) {
  if (!userId) throw new Error('Katılımcı kimliği yok');
  const { sessionID } = await post('/api/v1/sessions/start', {
    userID: userId,
    taskID: taskId,
    consentGiven: true,
  });
  return sessionID;
}

// Cevabı gönderir ve oturumu kapatır (doğru/yanlış bilgisi dönmez)
export async function submitAnswer(sessionId, finalAnswer) {
  await post('/api/v1/sessions/submit', { sessionID: sessionId, finalAnswer });
}

// Gönderilmemiş oturumu bırakır (STARTED -> ABANDONED). Zaten gönderilmişse backend 409 döner.
export async function abandonTask(sessionId) {
  await post(`/api/v1/sessions/${sessionId}/abandon`);
}
