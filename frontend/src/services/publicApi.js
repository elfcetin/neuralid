// Tanıtım sitesinin herkese açık uç noktası (docs/API.md): yalnızca toplu, anonim istatistikler
import { get } from './apiClient.js';

export function getPublicStats() {
  return get('/api/v1/public/stats');
}
