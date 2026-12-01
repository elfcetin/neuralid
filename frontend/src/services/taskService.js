import { get } from './apiClient';

// Tüm görevler, backend'in belirlediği çözülme sırasıyla (LOGIC → MATH → PUZZLE, sonra zorluk)
export async function listTasks() {
  return get('/api/v1/tasks');
}
