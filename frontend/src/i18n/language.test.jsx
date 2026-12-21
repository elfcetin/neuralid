// @vitest-environment jsdom
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, expect, test } from 'vitest';
import LanguageToggle from './LanguageToggle';
import LanguageProvider from './LanguageProvider';
import { detectLanguage, useText } from './language';

globalThis.IS_REACT_ACT_ENVIRONMENT = true;
afterEach(() => window.localStorage.clear());

test('dil: bağlantı > seçim > tarayıcı dili (Türkçe değilse İngilizce)', () => {
  expect(detectLanguage({ search: '?lang=en', stored: 'tr', languages: ['tr-TR'] })).toBe('en');
  expect(detectLanguage({ search: '?lang=xx', stored: 'en', languages: ['tr-TR'] })).toBe('en');
  expect(detectLanguage({ search: '', stored: null, languages: ['tr-TR', 'en'] })).toBe('tr');
  expect(detectLanguage({ search: '', stored: null, languages: ['de-DE', 'en-US'] })).toBe('en');
  expect(detectLanguage({ search: '', stored: null, languages: [] })).toBe('tr');
});

test('düğme dili değiştirir, seçim hatırlanır, <html lang> güncellenir', async () => {
  function Hello() {
    return <p>{useText({ tr: { hi: 'Merhaba' }, en: { hi: 'Hello' } }).hi}</p>;
  }
  const container = document.createElement('div');
  document.body.append(container);
  const root = createRoot(container);
  await act(async () => root.render(<LanguageProvider initial="tr"><LanguageToggle /><Hello /></LanguageProvider>));
  expect(container.querySelector('p').textContent).toBe('Merhaba');
  expect(container.querySelector('button').textContent).toBe('EN');
  await act(async () => container.querySelector('button').click());
  expect(container.querySelector('p').textContent).toBe('Hello');
  expect(container.querySelector('button').textContent).toBe('TR');
  expect(window.localStorage.getItem('neuralid-lang')).toBe('en');
  expect(document.documentElement.lang).toBe('en');
  act(() => root.unmount());
});
