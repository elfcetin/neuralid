import { get } from './apiClient';

// Katılımcının bir turu, backend'in belirlediği sırayla: TYPING, LOGIC ×2, MATH ×2, PUZZLE ×2, MOUSE
export async function getNextTasks(userId) {
  return get(`/api/v1/tasks/next?userID=${encodeURIComponent(userId)}`);
}

// Onay ekranındaki katılımcı kodu girişi görevi (CODE_ENTRY)
export async function getCodeEntryTask() {
  return get('/api/v1/tasks/code-entry');
}
