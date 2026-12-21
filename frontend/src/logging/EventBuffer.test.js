// Çalıştırma: npm test
import { test } from 'vitest';
import assert from 'node:assert/strict';
import {
  EventBuffer, MAX_BATCH_SIZE, MAX_EVENTS, MAX_EVENTS_WITH_MOVES, MAX_SEND_ATTEMPTS, sendBufferedEvents,
} from './EventBuffer.js';
import { createEvent } from './InteractionEvent.js';

test('olaylara 0..n sequenceNo verilir', () => {
  const buffer = new EventBuffer();
  buffer.onInteraction(createEvent('FOCUS', 'username'));
  buffer.onInteraction(createEvent('KEYSTROKE', 'LETTER'));
  assert.deepEqual(buffer.snapshot().map((e) => [e.eventType, e.value, e.sequenceNo]), [
    ['FOCUS', 'username', 0],
    ['KEYSTROKE', 'LETTER', 1],
  ]);
});

test('snapshot kopyadır; clear tamponu boşaltır ve sıra baştan başlar', () => {
  const buffer = new EventBuffer();
  buffer.onInteraction(createEvent('KEYSTROKE', 'LETTER'));
  const snap = buffer.snapshot();
  buffer.onInteraction(createEvent('KEYSTROKE', 'LETTER'));
  buffer.clear();
  assert.equal(snap.length, 1);
  assert.equal(buffer.snapshot().length, 0);
  buffer.onInteraction(createEvent('FOCUS', 'username'));
  assert.equal(buffer.snapshot()[0].sequenceNo, 0);
});

test('fare hareketi tamponu doldursa da tuş olaylarına yer kalır', () => {
  const buffer = new EventBuffer();
  for (let i = 0; i < MAX_EVENTS + 10; i++) buffer.onInteraction(createEvent('MOUSE_MOVE', '1,1'));
  assert.equal(buffer.snapshot().length, MAX_EVENTS_WITH_MOVES);
  for (let i = 0; i < MAX_EVENTS; i++) buffer.onInteraction(createEvent('KEYSTROKE', 'LETTER'));
  const events = buffer.snapshot();
  assert.equal(events.length, MAX_EVENTS);
  assert.equal(events.at(-1).sequenceNo, MAX_EVENTS - 1);
});

test('gönderim backend sınırına göre parçalanır ve sırayla gider', async () => {
  const events = Array.from({ length: MAX_BATCH_SIZE + 3 }, (_, i) => ({ sequenceNo: i }));
  const calls = [];
  await sendBufferedEvents('s1', events, async (body) => {
    calls.push([body.sessionID, body.events.length, body.events[0].sequenceNo]);
  });
  assert.deepEqual(calls, [['s1', MAX_BATCH_SIZE, 0], ['s1', 3, MAX_BATCH_SIZE]]);
});

test('boş tamponda istek atılmaz', async () => {
  let called = false;
  await sendBufferedEvents('s1', [], async () => { called = true; });
  assert.equal(called, false);
});

test('başarısız parça yeniden denenir; hakkı bitince hata fırlatılır', async () => {
  const events = Array.from({ length: MAX_BATCH_SIZE + 1 }, (_, i) => ({ sequenceNo: i }));
  let calls = 0;
  await sendBufferedEvents('s1', events, async () => {
    calls += 1;
    if (calls === 1) throw new Error('ağ');
  });
  assert.equal(calls, 3); // ilk parça 2 deneme, ikinci parça 1

  let attempts = 0;
  await assert.rejects(sendBufferedEvents('s1', events, async () => {
    attempts += 1;
    throw new Error('kapalı');
  }), /kapalı/);
  assert.equal(attempts, MAX_SEND_ATTEMPTS);
});
