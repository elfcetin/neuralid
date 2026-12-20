import { expect, test } from 'vitest';
import { MAX_ATTEMPTS, digitsOnly, initialState, isNumpadKey, parseCodes, submit } from './code';

const CODES = ['736431', '215208'];

test('kodlar içerikten okunur; bozuk içerik boş liste', () => {
  expect(parseCodes('736431 215208')).toEqual(CODES);
  expect(parseCodes(' 736431\n215208 ')).toEqual(CODES);
  expect(parseCodes('73643 215208')).toEqual([]);
  expect(parseCodes(null)).toEqual([]);
});

test('alana yalnızca altı rakam girer', () => {
  expect(digitsOnly('12a3-45678')).toBe('123456');
  expect(digitsOnly('')).toBe('');
});

test('doğru kod sıradakine geçer; boş gönderim yok sayılır', () => {
  expect(submit(initialState, CODES, '')).toMatchObject({ index: 0, clear: false });
  expect(submit(initialState, CODES, '736431')).toMatchObject({ index: 1, attempts: 0, wrong: 0, feedback: 'correct' });
});

test('yanlış kod yeniden istenir; üç yanlıştan sonra sıradakine geçilir (backend Entry.replay ile aynı)', () => {
  let s = initialState;
  for (let i = 1; i < MAX_ATTEMPTS; i++) {
    s = submit(s, CODES, '000000');
    expect(s).toMatchObject({ index: 0, attempts: i, wrong: i, feedback: 'wrong', clear: true });
  }
  s = submit(s, CODES, '000000');
  expect(s).toMatchObject({ index: 1, attempts: 0, wrong: MAX_ATTEMPTS, feedback: 'skipped' });
});

test('sayı tuş takımı: Numpad ile başlayan code', () => {
  expect(isNumpadKey('Numpad7')).toBe(true);
  expect(isNumpadKey('NumpadEnter')).toBe(true);
  expect(isNumpadKey('Digit7')).toBe(false);
  expect(isNumpadKey('Enter')).toBe(false);
  expect(isNumpadKey(undefined)).toBe(false);
});
