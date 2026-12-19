import { expect, test } from 'vitest';
import { COMPLETE_RATIO, compareTyped } from './paragraph';

test('karakterleri doğru, yanlış, sıradaki ve bekleyen olarak işaretler', () => {
  const r = compareTyped('Ağaç', 'Aga');
  expect(r.marks.map((m) => m.state)).toEqual(['correct', 'wrong', 'correct', 'current']);
  expect(r).toMatchObject({ typed: 3, total: 4, errors: 1, extra: 0, complete: false });
});

test('Türkçe harfler tek karakter sayılır; fazlası extra', () => {
  const r = compareTyped('şü', 'şüx');
  expect(r).toMatchObject({ typed: 2, total: 2, errors: 0, extra: 1, complete: true });
});

test('paragrafın sonuna yakın gelince tamamlanmış sayılır', () => {
  const target = 'a'.repeat(100);
  expect(compareTyped(target, 'a'.repeat(Math.ceil(100 * COMPLETE_RATIO) - 1)).complete).toBe(false);
  expect(compareTyped(target, 'b'.repeat(Math.ceil(100 * COMPLETE_RATIO))).complete).toBe(true); // hata engellemez
});

test('boş ya da eksik hedef hiçbir zaman tamamlanmaz', () => {
  expect(compareTyped('', 'abc').complete).toBe(false);
  expect(compareTyped(null, '').marks).toEqual([]);
});
