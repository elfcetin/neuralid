import { expect, test } from 'vitest';
import { passwordChecks, passwordError } from './password.js';

test('en az 10 karakter, harf ve rakam (backend ile aynı kural)', () => {
  expect(passwordError('abcdefghi1')).toBeNull();
  expect(passwordError('şğüçöıŞĞÜ7')).toBeNull();
  expect(passwordError('!!!!!!!!a1')).toBeNull();
  expect(passwordError('abcdefgh1')).toBe('Şifre en az 10 karakter olmalı.');
  expect(passwordError('abcdefghij')).toBe('Şifre en az bir harf ve bir rakam içermeli.');
  expect(passwordError('1234567890')).toBe('Şifre en az bir harf ve bir rakam içermeli.');
  expect(passwordError(`${'a'.repeat(63)}1`)).toBeNull();
  expect(passwordError(`${'a'.repeat(64)}1`)).toBe('Şifre çok uzun.');
  expect(passwordError(`${'ş'.repeat(36)}1`)).toBe('Şifre çok uzun.'); // 73 bayt
});

test('anlık kural listesi passwordError ile aynı kuralları işaretler', () => {
  const ok = (password) => Object.fromEntries(passwordChecks(password).map((c) => [c.key, c.ok]));
  expect(ok('')).toEqual({ length: false, letter: false, digit: false });
  expect(ok('abc1')).toEqual({ length: false, letter: true, digit: true });
  expect(ok('1234567890')).toEqual({ length: true, letter: false, digit: true });
  expect(ok('şğüçöıŞĞÜ7')).toEqual({ length: true, letter: true, digit: true });
  for (const password of ['abcdefghi1', 'abcdefgh1', 'abcdefghij', '1234567890']) {
    expect(passwordChecks(password).every((c) => c.ok)).toBe(passwordError(password) === null);
  }
});
