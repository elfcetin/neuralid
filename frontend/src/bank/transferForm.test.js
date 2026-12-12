// Çalıştırma: npm test
import { test } from 'vitest';
import assert from 'node:assert/strict';
import { TRANSFER_INSTRUCTION } from './instructions.js';
import { isValidIbanFormat, normalizeIban, parseAmount, validateTransfer } from './transferForm.js';

// Açıklama sunucudan gelir; burada herhangi bir metin yeter
const FILLED = { ...TRANSFER_INSTRUCTION, description: 'kira' };

test('talimat kartındaki değerler formu geçer', () => {
  assert.deepEqual(validateTransfer(FILLED), {});
});

test('boş form her alan için hata verir', () => {
  assert.deepEqual(Object.keys(validateTransfer({})).sort(), ['amount', 'description', 'iban', 'recipient']);
});

test('IBAN: boşluk ve küçük harf normalize edilir, yalnızca TR + 24 rakam', () => {
  assert.equal(normalizeIban(' tr00 0000 1234 '), 'TR0000001234');
  assert.ok(isValidIbanFormat('TR00 0000 1234 5678 9012 3456 78'));
  assert.ok(isValidIbanFormat('tr000000123456789012345678'));
  assert.ok(!isValidIbanFormat('TR00 0000 1234 5678 9012 3456 7'));   // 23 rakam
  assert.ok(!isValidIbanFormat('DE00 0000 1234 5678 9012 3456 78'));
  assert.ok(!isValidIbanFormat('TR00 0000 1234 5678 9012 3456 7X'));
});

test('tutar: Türkçe biçim', () => {
  assert.equal(parseAmount('250'), 250);
  assert.equal(parseAmount('250,00'), 250);
  assert.equal(parseAmount('250,5'), 250.5);
  assert.equal(parseAmount(' 1.250,75 '), 1250.75);
  assert.equal(parseAmount('1250,75'), 1250.75);
  for (const bad of ['', 'abc', '250.00', '1,2,3', '1.25', '250,123', '-5', '12.34,5']) {
    assert.equal(parseAmount(bad), null, bad);
  }
});

test('tutar sıfır ya da çok büyükse hata', () => {
  const base = FILLED;
  assert.ok(validateTransfer({ ...base, amount: '0' }).amount);
  assert.ok(validateTransfer({ ...base, amount: '0,00' }).amount);
  assert.ok(validateTransfer({ ...base, amount: '2.000.000' }).amount);
});

test('yalnızca boşluktan oluşan alıcı ve açıklama geçersiz', () => {
  const errors = validateTransfer({ ...FILLED, recipient: '   ', description: ' ' });
  assert.deepEqual(Object.keys(errors).sort(), ['description', 'recipient']);
});
