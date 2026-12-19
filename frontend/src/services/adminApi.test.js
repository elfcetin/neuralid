import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import * as admin from './adminApi.js';

beforeEach(() => vi.stubGlobal('fetch', vi.fn(async () => new Response('{"ok":true}', { status: 200 }))));
afterEach(() => vi.unstubAllGlobals());

const lastCall = () => {
  const [path, options] = fetch.mock.lastCall;
  return [path, options.headers];
};

test('her istek X-Admin-Token ile API.md\'deki yola gider', async () => {
  const header = { 'X-Admin-Token': 't0k' };
  await admin.listSessions('t0k');
  expect(lastCall()).toEqual(['/api/v1/admin/sessions', header]);
  await admin.getSession('t0k', 'b/1');
  expect(lastCall()).toEqual(['/api/v1/admin/sessions/b%2F1', header]);
  await admin.getRiskConfig('t0k');
  expect(lastCall()).toEqual(['/api/v1/admin/risk-config', header]);
});

test('boş filtreler gönderilmez', async () => {
  await admin.listSessions('t', { genuine: 'false', mode: '', action: 'BLOCK', before: null, limit: 50 });
  expect(lastCall()[0]).toBe('/api/v1/admin/sessions?genuine=false&action=BLOCK&limit=50');
});
