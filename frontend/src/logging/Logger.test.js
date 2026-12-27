// @vitest-environment jsdom
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import { setVisibility } from '../test/domEvents.js';
import { createEvent } from './InteractionEvent.js';
import { Logger } from './Logger.js';

let logger;

beforeEach(() => {
  vi.spyOn(console, 'warn').mockImplementation(() => {});
  logger = new Logger();
});

afterEach(async () => {
  await logger.endSession().catch(() => {});
  vi.restoreAllMocks();
  delete document.visibilityState;
});

function at(type, value, timestamp) {
  return { ...createEvent(type, value), timestamp };
}

test('sekmeye dönüş duraksama üretmez ve duraksama sayacını sıfırlamaz', async () => {
  const sent = [];
  logger.startSession('s1', async ({ events }) => { sent.push(...events); });
  const t0 = logger.lastEventTime;
  logger.onInteraction(at('FOCUS', 'page', t0 + 3000));
  logger.onInteraction(at('MOUSE_CLICK', 'menu-transfer', t0 + 5000));
  await logger.endSession();

  expect(sent.map((e) => [e.eventType, e.value, e.sequenceNo])).toEqual([
    ['FOCUS', 'page', 0], ['PAUSE', '5000', 1], ['MOUSE_CLICK', 'menu-transfer', 2],
  ]);
});

test('endSession geçici hatada yeniden dener, kalıcı hatada fırlatır', async () => {
  const send = vi.fn().mockRejectedValueOnce(new Error('ağ')).mockResolvedValue(null);
  logger.startSession('s1', send);
  logger.onInteraction(createEvent('KEYSTROKE', 'LETTER'));
  await logger.endSession();
  expect(send).toHaveBeenCalledTimes(2);

  const down = vi.fn().mockRejectedValue(new Error('ağ'));
  logger.startSession('s2', down);
  logger.onInteraction(createEvent('KEYSTROKE', 'LETTER'));
  await expect(logger.endSession()).rejects.toThrow('ağ');
  expect(down).toHaveBeenCalledTimes(3);
});

test('çıkışta gönderim ile süren sync çakışınca yeni olaylar kaybolmaz', async () => {
  const sent = [];
  let finishFirst;
  const send = vi.fn(({ events }, options) => {
    sent.push(...events.map((e) => e.sequenceNo));
    if (options?.keepalive || send.mock.calls.length > 1) return Promise.resolve();
    return new Promise((resolve) => { finishFirst = resolve; });
  });
  logger.startSession('s1', send);
  logger.onInteraction(createEvent('KEYSTROKE', 'LETTER'));
  logger.syncData();
  await Promise.resolve();
  await Promise.resolve();
  setVisibility('hidden');                                    // aynı olay keepalive ile de gider
  await Promise.resolve();
  logger.onInteraction(createEvent('KEY_UP', 'LETTER'));      // henüz gönderilmedi
  finishFirst();
  await logger.endSession();

  expect(sent).toContain(1);
});

// NID-017, NID-035: kesinti ne kadar sürerse sürsün olaylar kaybolmaz
test('uzun kesintiden sonra bütün olaylar sırayla ve bir kez gönderilir', async () => {
  vi.useFakeTimers();
  try {
    const sent = [];
    let online = false;
    const send = vi.fn(async ({ events }) => {
      if (!online) throw new Error('ağ');
      sent.push(...events.map((e) => e.sequenceNo));
    });
    logger.startSession('s1', send);
    const t0 = logger.lastEventTime;
    for (let i = 0; i < 120; i++) logger.onInteraction(at('KEYSTROKE', 'LETTER', t0));
    await vi.advanceTimersByTimeAsync(60_000);
    expect(sent).toEqual([]);
    expect(logger.eventsBuffer).toHaveLength(120);

    online = true;
    await vi.advanceTimersByTimeAsync(5_000);
    expect(sent).toEqual([...Array(120).keys()]);
    await logger.endSession();
    expect(sent).toHaveLength(120);
  } finally {
    vi.useRealTimers();
  }
});

test('bağlantı yokken her tuşta istek atılmaz, zamanlayıcı dener; düzelince eşik yine çalışır', async () => {
  vi.useFakeTimers();
  try {
    let online = false;
    const send = vi.fn(async () => { if (!online) throw new Error('ağ'); });
    logger.startSession('s1', send);
    const t0 = logger.lastEventTime;
    for (let i = 0; i < 50; i++) logger.onInteraction(at('KEYSTROKE', 'LETTER', t0));
    await vi.advanceTimersByTimeAsync(0);
    expect(send).toHaveBeenCalledTimes(1);
    for (let i = 0; i < 30; i++) logger.onInteraction(at('KEYSTROKE', 'LETTER', t0));
    await vi.advanceTimersByTimeAsync(0);
    expect(send).toHaveBeenCalledTimes(1);

    online = true;
    await vi.advanceTimersByTimeAsync(5_000);
    expect(send).toHaveBeenCalledTimes(2);
    for (let i = 0; i < 50; i++) logger.onInteraction(at('KEYSTROKE', 'LETTER', t0));
    await vi.advanceTimersByTimeAsync(0);
    expect(send).toHaveBeenCalledTimes(3);
  } finally {
    vi.useRealTimers();
  }
});

test('segment kapanırken bağlantı hâlâ yoksa hata fırlatılır', async () => {
  vi.useFakeTimers();
  try {
    logger.startSession('s1', async () => { throw new Error('ağ'); });
    logger.onInteraction(createEvent('KEYSTROKE', 'LETTER'));
    await vi.advanceTimersByTimeAsync(30_000);
    await expect(logger.endSession()).rejects.toThrow('ağ');
  } finally {
    vi.useRealTimers();
  }
});
