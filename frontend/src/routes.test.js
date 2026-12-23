import { expect, test } from 'vitest';
import { Page, resolveRoute } from './routes.js';

test('kök tanıtım sitesi; uygulama /test, panel /admin', () => {
  expect(resolveRoute('/')).toEqual({ page: Page.SITE });
  expect(resolveRoute('/test')).toEqual({ page: Page.TEST });
  expect(resolveRoute('/test/')).toEqual({ page: Page.TEST });
  expect(resolveRoute('/test', '?demo=1')).toEqual({ page: Page.TEST });
  expect(resolveRoute('/admin', '?session=x')).toEqual({ page: Page.ADMIN });
});

test('eski /?demo=1 bağlantısı aynı sorguyla /test\'e yönlenir', () => {
  expect(resolveRoute('/', '?demo=1')).toEqual({ redirect: '/test?demo=1' });
  expect(resolveRoute('', '?demo=1&x=2')).toEqual({ redirect: '/test?demo=1&x=2' });
  expect(resolveRoute('/', '?utm=x')).toEqual({ page: Page.SITE });
});

test('önizleme yalnızca geliştirmede; bilinmeyen adres "sayfa bulunamadı"', () => {
  expect(resolveRoute('/onizleme')).toEqual({ page: Page.NOT_FOUND });
  expect(resolveRoute('/onizleme', '', { dev: true })).toEqual({ page: Page.PREVIEW });
  expect(resolveRoute('/yok')).toEqual({ page: Page.NOT_FOUND });
  expect(resolveRoute('/test/eski')).toEqual({ page: Page.NOT_FOUND });
});
