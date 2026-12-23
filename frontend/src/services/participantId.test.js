// Çalıştırma: npm test
import { test } from 'vitest';
import assert from 'node:assert/strict';
import { validate, version } from 'uuid';
import {
  NEURALID_NAMESPACE,
  isValidParticipantCode,
  normalizeParticipantCode,
  participantUserId,
  CODE_ALPHABET,
  generateParticipantCode,
  loadSavedCode,
  saveCode,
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


test('yeni kod: NID- ve karışmayan 5 karakter, kurala uyar, her seferinde farklı', () => {
  const code = generateParticipantCode();
  assert.match(code, /^NID-[23456789ABCDEFGHJKMNPQRSTUVWXYZ]{5}$/);
  assert.equal(isValidParticipantCode(code), true);
  const a = CODE_ALPHABET;
  assert.equal(generateParticipantCode(() => [0, 1, 2, 30, 31]), `NID-${a[0]}${a[1]}${a[2]}${a[30]}${a[0]}`);
  const many = new Set(Array.from({ length: 200 }, () => generateParticipantCode()));
  assert.ok(many.size > 195);
});

test('kod tarayıcıda hatırlanır; geçersiz ya da depolama yoksa boş', () => {
  const store = new Map();
  const original = Object.getOwnPropertyDescriptor(globalThis, 'localStorage');
  const setStorage = (value) => Object.defineProperty(globalThis, 'localStorage', { value, configurable: true });
  setStorage({ getItem: (k) => store.get(k) ?? null, setItem: (k, v) => store.set(k, v) });
  try {
    assert.equal(loadSavedCode(), '');
    saveCode(' nid-abcde ');
    assert.equal(loadSavedCode(), 'NID-ABCDE');
    store.set('neuralid-participant-code', 'geçersiz kod!');
    assert.equal(loadSavedCode(), '');
    setStorage({ getItem: () => { throw new Error('kapalı'); }, setItem: () => { throw new Error('kapalı'); } });
    assert.equal(loadSavedCode(), '');
    saveCode('P07');
  } finally {
    if (original) Object.defineProperty(globalThis, 'localStorage', original);
    else delete globalThis.localStorage;
  }
});
