import { expect, test } from 'vitest';
import { LOW_ACCURACY, compareTyped, offersRetry } from './paragraph';

test('karakterleri doğru, yanlış, sıradaki ve bekleyen olarak işaretler', () => {
  const r = compareTyped('Ağaç', 'Aga');
  expect(r.marks.map((m) => m.state)).toEqual(['correct', 'wrong', 'correct', 'current']);
  expect(r).toMatchObject({ typed: 3, total: 4, errors: 1, extra: 0, complete: false });
});

test('Türkçe harfler tek karakter sayılır; fazlası extra', () => {
  const r = compareTyped('şü', 'şüx');
  expect(r).toMatchObject({ typed: 2, total: 2, errors: 0, extra: 1, complete: true, accuracy: 1 });
});

test('metnin sonuna gelince tamamlanır (%95 yetmez); hatalar engellemez', () => {
  const target = 'a'.repeat(100);
  expect(compareTyped(target, 'a'.repeat(99)).complete).toBe(false);
  expect(compareTyped(target, 'a'.repeat(95)).complete).toBe(false);
  expect(compareTyped(target, 'b'.repeat(100)).complete).toBe(true);
});

test('doğruluk %80 altındaysa metnin sonunda bir kez tekrar önerilir', () => {
  const target = 'a'.repeat(10);
  const low = compareTyped(target, 'aaaaaaabbb');         // %70
  const ok = compareTyped(target, 'aaaaaaaabb');          // %80: sınırda, öneri yok
  expect(low.accuracy).toBeCloseTo(0.7);
  expect(ok.accuracy).toBeCloseTo(LOW_ACCURACY);
  expect(offersRetry(low, false)).toBe(true);
  expect(offersRetry(low, true)).toBe(false);             // hak bir kez
  expect(offersRetry(ok, false)).toBe(false);
  expect(offersRetry(compareTyped(target, 'bbb'), false)).toBe(false); // sona gelinmeden yok
});

test('boş ya da eksik hedef hiçbir zaman tamamlanmaz', () => {
  expect(compareTyped('', 'abc').complete).toBe(false);
  expect(compareTyped(null, '').marks).toEqual([]);
});
