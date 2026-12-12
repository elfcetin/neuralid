// Çalıştırma: npm test
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { MARKET_DESCRIPTION, fakeAccount, formatDate, formatIban, formatTRY, seededRandom } from './fakeAccount.js';

const TODAY = new Date(2026, 11, 12);

test('aynı kod ve gün → aynı hesap verisi', () => {
  assert.deepEqual(fakeAccount('P07', TODAY), fakeAccount('P07', TODAY));
});

test('farklı kod → farklı hesap verisi', () => {
  const a = fakeAccount('P07', TODAY);
  const b = fakeAccount('P08', TODAY);
  assert.notEqual(a.iban, b.iban);
  assert.notEqual(a.balance, b.balance);
});

test('IBAN: TR00 + 22 rakam (kontrol hanesi 00, gerçek hesap olamaz)', () => {
  for (const code of ['P01', 'P07', 'AB-12', 'ZZ']) {
    assert.match(fakeAccount(code, TODAY).iban, /^TR00\d{22}$/);
  }
});

test('her hesapta tam bir market alışverişi ve bir maaş var; tarihler yeniden eskiye', () => {
  for (const code of ['P01', 'P02', 'P03', 'P04', 'P05', 'X9']) {
    const { transactions, balance } = fakeAccount(code, TODAY);
    assert.equal(transactions.length, 6);
    assert.equal(transactions.filter((t) => t.description === MARKET_DESCRIPTION).length, 1);
    const salary = transactions.filter((t) => t.description === 'Maaş');
    assert.equal(salary.length, 1);
    assert.ok(salary[0].amount > 0);
    assert.ok(transactions.filter((t) => t.description !== 'Maaş').every((t) => t.amount < 0));
    const dates = transactions.map((t) => t.date);
    assert.deepEqual(dates, [...dates].sort().reverse());
    assert.ok(dates.every((d) => d < '2026-12-12'));
    assert.ok(balance >= 4000 && balance <= 40000);
  }
});

test('market alışverişi her hesapta aynı sırada değil', () => {
  const positions = new Set();
  for (let i = 0; i < 30; i++) {
    positions.add(fakeAccount(`P${i}`, TODAY).transactions.findIndex((t) => t.description === MARKET_DESCRIPTION));
  }
  assert.ok(positions.size > 1);
});

test('seededRandom [0, 1) aralığında ve tekrarlanabilir', () => {
  const a = seededRandom('x');
  const b = seededRandom('x');
  for (let i = 0; i < 100; i++) {
    const v = a();
    assert.equal(v, b());
    assert.ok(v >= 0 && v < 1);
  }
});

test('biçimlendirme: TL, IBAN grupları, tarih', () => {
  assert.equal(formatIban('TR001234567890123456789012'), 'TR00 1234 5678 9012 3456 7890 12');
  assert.match(formatTRY(1250.5), /1\.250,50/);
  assert.equal(formatDate('2026-12-03'), '3 Aralık');
});
