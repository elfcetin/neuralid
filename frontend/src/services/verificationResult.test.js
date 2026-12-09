// Çalıştırma: npm test
import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  applyVerification,
  averageScore,
  averageScoreLabel,
  overallVerdict,
  scoreLabel,
  statusLabel,
  statusTone,
} from './verificationResult.js';
import { pollVerification } from './verificationService.js';

const done = (result) => ({ state: 'done', result });
const enrolling = (n = 2) =>
  done({ status: 'ENROLLING', enrolledCount: n, requiredSessions: 3, score: null, threshold: null });
const accepted = (score = 1.4237) =>
  done({ status: 'ACCEPTED', enrolledCount: 3, requiredSessions: 3, score, threshold: 3 });
const rejected = (score = 4.5) =>
  done({ status: 'REJECTED', enrolledCount: 3, requiredSessions: 3, score, threshold: 3 });
const pending = { state: 'pending' };
const failed = { state: 'failed' };

test('durum metni eşlemesi', () => {
  assert.equal(statusLabel(enrolling(2)), 'Kayıt (2/3)');
  assert.equal(statusLabel(enrolling(1)), 'Kayıt (1/3)');
  assert.equal(statusLabel(accepted()), 'Doğrulandı');
  assert.equal(statusLabel(rejected()), 'Şüpheli');
  assert.equal(statusLabel(pending), 'Bekleniyor…');
  assert.equal(statusLabel(undefined), 'Bekleniyor…');
  assert.equal(statusLabel(failed), 'İşlenemedi');
});

test('renk tonu: yalnızca Doğrulandı yeşil, Şüpheli kırmızı', () => {
  assert.equal(statusTone(accepted()), 'accepted');
  assert.equal(statusTone(rejected()), 'rejected');
  for (const e of [enrolling(), pending, failed]) assert.equal(statusTone(e), 'neutral');
});

test('skor: 2 ondalık, virgülle, eşikle birlikte; ENROLLING ve sonuçsuzda "—"', () => {
  assert.equal(scoreLabel(accepted(1.4237)), '1,42 / eşik 3,00');
  assert.equal(scoreLabel(rejected(4.5)), '4,50 / eşik 3,00');
  assert.equal(scoreLabel(enrolling()), '—');
  assert.equal(scoreLabel(pending), '—');
  assert.equal(scoreLabel(failed), '—');
});

test('genel karar: X/Y, Y = karar verilen görevler', () => {
  assert.equal(
    overallVerdict([accepted(), accepted(), rejected(), enrolling(3), accepted(), accepted()]),
    '4/5 görev doğrulandı'
  );
  assert.equal(overallVerdict([rejected(), rejected()]), '0/2 görev doğrulandı');
  // Bekleyen olsa da gelen kararlar gösterilir (sonuç geldikçe güncellenir)
  assert.equal(overallVerdict([accepted(), pending]), '1/1 görev doğrulandı');
});

test('genel karar: hepsi ENROLLING -> profil oluşturuluyor', () => {
  const all = [1, 1, 2, 2, 1, 2].map((n) => enrolling(n));
  assert.equal(overallVerdict(all), 'Profil oluşturuluyor: bir tur daha gerekli');
  assert.equal(overallVerdict([enrolling(), failed]), 'Profil oluşturuluyor: bir tur daha gerekli');
});

test('genel karar: bekleyen ya da işlenemeyen', () => {
  assert.equal(overallVerdict([enrolling(), pending]), 'Sonuçlar bekleniyor…');
  assert.equal(overallVerdict([failed, failed]), 'Sonuçlar işlenemedi');
  assert.equal(overallVerdict([]), 'Sonuçlar işlenemedi');
});

test('sorgu: sonuç gelene kadar dener, 10 denemede durur', async () => {
  const noWait = async () => {};
  let calls = 0;
  const result = await pollVerification('s1', {
    wait: noWait,
    fetchOnce: async () => (++calls < 3 ? null : { status: 'ACCEPTED' }),
  });
  assert.deepEqual(result, { status: 'ACCEPTED' });
  assert.equal(calls, 3);

  calls = 0;
  const none = await pollVerification('s2', {
    wait: noWait,
    fetchOnce: async () => { calls++; return null; },
  });
  assert.equal(none, null);
  assert.equal(calls, 10);
});

test('aynı tipteki iki görev ayrı satırda kendi skorunu gösterir', () => {
  let rows = [
    { sessionId: 'a', order: 3, taskType: 'LOGIC', entry: pending },
    { sessionId: 'b', order: 4, taskType: 'LOGIC', entry: pending },
    { sessionId: 'c', order: 5, taskType: 'MATH', entry: pending },
  ];
  // Sonuçlar ters sırada gelir
  rows = applyVerification(rows, 'b', accepted(2.5));
  rows = applyVerification(rows, 'a', accepted(1.25));

  assert.equal(scoreLabel(rows[0].entry), '1,25 / eşik 3,00');
  assert.equal(scoreLabel(rows[1].entry), '2,50 / eşik 3,00');
  assert.equal(statusLabel(rows[2].entry), 'Bekleniyor…');
  assert.equal(rows.length, 3);
});

test('turun ortalama skoru: yalnızca skoru olan görevler', () => {
  const entries = [accepted(1), rejected(4), accepted(1.6), enrolling(), pending, failed];
  assert.ok(Math.abs(averageScore(entries) - 2.2) < 1e-9);
  assert.equal(averageScoreLabel(entries), 'Turun ortalama skoru: 2,20 (3 görev)');
});

test('turun ortalama skoru: skor yoksa "—"', () => {
  assert.equal(averageScore([enrolling(), pending]), null);
  assert.equal(averageScoreLabel([enrolling(), failed]), 'Turun ortalama skoru: —');
  assert.equal(averageScoreLabel([]), 'Turun ortalama skoru: —');
});
