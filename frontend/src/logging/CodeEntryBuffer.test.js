// Çalıştırma: npm test
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { CodeEntryBuffer, MAX_BATCH_SIZE, MAX_EVENTS, sendCodeEntryEvents } from './CodeEntryBuffer.js';

test('tuşun kendisi değil kategorisi kaydedilir, sequenceNo 0..n', () => {
  const buffer = new CodeEntryBuffer();
  buffer.keyDown('Shift');
  buffer.keyDown('P');
  buffer.keyUp('P');
  buffer.keyUp('Shift');
  buffer.keyDown('7');
  buffer.keyUp('7');
  buffer.keyDown('Backspace');
  buffer.keyUp('Backspace');

  const events = buffer.snapshot();
  assert.deepEqual(
    events.map((e) => [e.eventType, e.value, e.sequenceNo]),
    [
      ['KEYSTROKE', 'MODIFIER', 0],
      ['KEYSTROKE', 'LETTER', 1],
      ['KEY_UP', 'LETTER', 2],
      ['KEY_UP', 'MODIFIER', 3],
      ['KEYSTROKE', 'DIGIT', 4],
      ['KEY_UP', 'DIGIT', 5],
      ['DELETION', null, 6],
      ['KEY_UP', 'DELETION', 7],
    ],
  );
  assert.ok(events.every((e) => Number.isInteger(e.timestamp)));
  assert.ok(!JSON.stringify(events).includes('"P"'), 'ham tuş gönderilmemeli');
});

test('basılı tutma tekrarları atlanır', () => {
  const buffer = new CodeEntryBuffer();
  buffer.keyDown('a');
  buffer.keyDown('a', true);
  buffer.keyDown('a', true);
  assert.equal(buffer.snapshot().length, 1);
});

test('snapshot kopyadır; clear tamponu boşaltır', () => {
  const buffer = new CodeEntryBuffer();
  buffer.keyDown('a');
  const snap = buffer.snapshot();
  buffer.keyDown('b');
  buffer.clear();
  assert.equal(snap.length, 1);
  assert.equal(buffer.snapshot().length, 0);
});

test('en fazla MAX_EVENTS olay tutulur', () => {
  const buffer = new CodeEntryBuffer();
  for (let i = 0; i < MAX_EVENTS + 10; i++) buffer.keyUp('a');
  assert.equal(buffer.snapshot().length, MAX_EVENTS);
});

test('gönderim backend sınırına göre parçalanır ve sırayla gider', async () => {
  const events = Array.from({ length: MAX_BATCH_SIZE + 3 }, (_, i) => ({ sequenceNo: i }));
  const calls = [];
  await sendCodeEntryEvents('s1', events, async (path, body) => {
    calls.push([path, body.sessionID, body.events.length, body.events[0].sequenceNo]);
  });
  assert.deepEqual(calls, [
    ['/api/v1/logs/sync', 's1', MAX_BATCH_SIZE, 0],
    ['/api/v1/logs/sync', 's1', 3, MAX_BATCH_SIZE],
  ]);
});

test('boş tamponda istek atılmaz', async () => {
  let called = false;
  await sendCodeEntryEvents('s1', [], async () => { called = true; });
  assert.equal(called, false);
});
