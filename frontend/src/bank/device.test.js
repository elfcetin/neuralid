import { expect, test } from 'vitest';
import { MIN_WIDTH, isDesktopCapable } from './device';

const win = (fine, width) => ({ matchMedia: () => ({ matches: fine }), innerWidth: width });

test('fare/trackpad ve yeterli genişlik: masaüstü; dokunmatik ya da dar ekran: değil', () => {
  expect(isDesktopCapable(win(true, 1280))).toBe(true);
  expect(isDesktopCapable(win(false, 1280))).toBe(false);   // tablet
  expect(isDesktopCapable(win(true, MIN_WIDTH - 1))).toBe(false);
  expect(isDesktopCapable(win(false, 390))).toBe(false);    // telefon
  expect(isDesktopCapable({})).toBe(true);                  // matchMedia yok: engelleme
});
