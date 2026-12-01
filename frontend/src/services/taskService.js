import { get } from './apiClient';

// Veritabanındaki 6 örnek görev (V2__seed_tasks.sql), çözülme sırasıyla
const DEMO_TASK_IDS = [
  '11111111-1111-1111-1111-111111111101',
  '11111111-1111-1111-1111-111111111102',
  '22222222-2222-2222-2222-222222222201',
  '22222222-2222-2222-2222-222222222202',
  '33333333-3333-3333-3333-333333333301',
  '33333333-3333-3333-3333-333333333302',
];

// TODO: GET /api/v1/tasks hazır olunca tek bir get('/api/v1/tasks') çağrısıyla değiştir
export async function listTasks() {
  return Promise.all(DEMO_TASK_IDS.map((id) => get(`/api/v1/tasks/${id}`)));
}