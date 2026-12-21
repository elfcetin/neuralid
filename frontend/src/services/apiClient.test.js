import { expect, test } from 'vitest';
import { apiUrl } from './apiClient';

test('API adresi: varsayılan aynı origin, VITE_API_BASE verilirse önüne eklenir', () => {
  expect(apiUrl('/api/v1/public/stats', '')).toBe('/api/v1/public/stats');
  expect(apiUrl('/api/v1/public/stats', 'https://api.example')).toBe('https://api.example/api/v1/public/stats');
  expect(apiUrl('/api/health', 'https://api.example//')).toBe('https://api.example/api/health');
  expect(apiUrl('/api/health')).toBe('/api/health');   // testte ortam değişkeni yok
});
