import { expect, test } from 'vitest';
import { passwordError } from './password.js';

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
