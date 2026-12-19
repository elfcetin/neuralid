// @vitest-environment jsdom
import { afterEach, expect, test, vi } from 'vitest';
import { THEME_STORAGE_KEY, initialTheme, saveTheme, storedTheme } from './theme.js';

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
  window.localStorage.clear();
});

function stubSystem(dark) {
  vi.stubGlobal('matchMedia', vi.fn(() => ({ matches: dark, addEventListener() {}, removeEventListener() {} })));
}

test('seçim yoksa sistem ayarına uyar', () => {
  stubSystem(true);
  expect(initialTheme()).toBe('dark');
  stubSystem(false);
  expect(initialTheme()).toBe('light');
});

test('matchMedia yoksa açık tema', () => {
  vi.stubGlobal('matchMedia', undefined);
  expect(initialTheme()).toBe('light');
});

test('saklanan seçim sistem ayarından önce gelir; geçersiz değer yok sayılır', () => {
  stubSystem(true);
  saveTheme('light');
  expect(initialTheme()).toBe('light');
  window.localStorage.setItem(THEME_STORAGE_KEY, 'mor');
  expect(storedTheme()).toBeNull();
  expect(initialTheme()).toBe('dark');
});

test('localStorage hata atarsa tema yine belirlenir', () => {
  stubSystem(false);
  vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => { throw new Error('SecurityError'); });
  vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new Error('QuotaExceededError'); });
  expect(() => saveTheme('dark')).not.toThrow();
  expect(storedTheme()).toBeNull();
  expect(initialTheme()).toBe('light');
});
