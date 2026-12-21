// @vitest-environment jsdom
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { expect, test } from 'vitest';
import NotFoundPage from './NotFoundPage';

globalThis.IS_REACT_ACT_ENVIRONMENT = true;

test('bilinmeyen adres: başlık, ana sayfa ve test bağlantısı', async () => {
  const container = document.createElement('div');
  document.body.append(container);
  const root = createRoot(container);
  await act(async () => root.render(<NotFoundPage />));
  expect(container.querySelector('h1').textContent).toBe('Sayfa bulunamadı');
  expect([...container.querySelectorAll('a.btn')].map((a) => a.getAttribute('href'))).toEqual(['/', '/test']);
  expect(document.title).toContain('Sayfa bulunamadı');
  act(() => root.unmount());
});
