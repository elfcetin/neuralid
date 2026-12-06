// Çalıştırma: npm test  (Node'un yerleşik test koşucusu; ek bağımlılık yok)
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { validate, version } from 'uuid';
import {
  NEURALID_NAMESPACE,
  isValidParticipantCode,
  normalizeParticipantCode,
  participantUserId,
} from './participantId.js';

// v5('P07', NEURALID_NAMESPACE) — namespace üretildiğinde hesaplandı
const PINNED_P07 = '6f35c497-ba2b-557c-89b2-6da0bbaf7829';

test('aynı kod -> aynı UUID (v5)', () => {
  const a = participantUserId('P07');
  assert.equal(a, participantUserId('P07'));
  assert.ok(validate(a));
  assert.equal(version(a), 5);
});

test('farklı kod -> farklı UUID', () => {
  assert.notEqual(participantUserId('P07'), participantUserId('P08'));
});

test('"p07 " ile "P07" aynı UUID', () => {
  assert.equal(normalizeParticipantCode('  p07 '), 'P07');
  assert.equal(participantUserId('p07 '), participantUserId('P07'));
});

test('namespace sabit: P07 için UUID değişmemeli', () => {
  // Bu değer değişirse namespace ya da normalizasyon değişmiştir: eski veriler eşleşmez.
  assert.equal(NEURALID_NAMESPACE, '51662971-fb17-4646-8158-03126c16a352');
  assert.equal(participantUserId('P07'), PINNED_P07);
});

test('kod kuralı: 2–20 karakter, harf/rakam/tire', () => {
  for (const ok of ['P7', 'p07', 'AB-12', 'x'.repeat(20), ' ab ']) {
    assert.ok(isValidParticipantCode(ok), ok);
  }
  for (const bad of ['', 'P', 'x'.repeat(21), 'P 07', 'P_07', 'Ş01', 'P07!']) {
    assert.ok(!isValidParticipantCode(bad), bad);
  }
  assert.throws(() => participantUserId('P'));
});

