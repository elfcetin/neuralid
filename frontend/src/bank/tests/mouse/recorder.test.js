// @vitest-environment jsdom
import { expect, test } from 'vitest';
import { MouseEventType, createRecorder, deviceInfo, formatPoint, normalize, samplesOf } from './recorder';

test('koordinatlar alana göre 0–1; ölçü yoksa alan boyutu kullanılır', () => {
  expect(normalize(500, 300, { left: 100, top: 50, width: 800, height: 500 }, { width: 800, height: 500 }))
    .toEqual({ x: 0.5, y: 0.5 });
  expect(normalize(400, 250, { left: 0, top: 0, width: 0, height: 0 }, { width: 800, height: 500 }))
    .toEqual({ x: 0.5, y: 0.5 });
  expect(formatPoint({ x: 0.123456, y: 1 })).toBe('0.1235,1.0000');
});

test('birleştirilmiş örnekler varsa hepsi, yoksa olayın kendisi', () => {
  const e = { clientX: 1 };
  expect(samplesOf(e)).toEqual([e]);
  expect(samplesOf({ ...e, getCoalescedEvents: () => [] })).toHaveLength(1);
  expect(samplesOf({ getCoalescedEvents: () => [{ clientX: 1 }, { clientX: 2 }] })).toHaveLength(2);
});

test('cihaz bilgisi: seçim, ekran, pencere, devicePixelRatio, alan', () => {
  window.devicePixelRatio = 2;
  const info = deviceInfo('trackpad', { width: 800, height: 500 }, { width: 0, height: 0 });
  expect(info).toMatch(/^choice=trackpad;screen=\d+x\d+;dpr=2;window=\d+x\d+;arena=800x500;arenaPx=800x500$/);
  expect(deviceInfo(null, { width: 1, height: 1 }, { width: 1, height: 1 })).toContain('choice=unknown');
});

test('kayıt: zaman damgası epoch ms, once tek kez, işaretçi türü değişince', () => {
  const r = createRecorder('MOUSE_TARGET');
  r.add(MouseEventType.TARGET_SHOWN, 0, 12.345);
  r.once(MouseEventType.DEVICE, 'a');
  r.once(MouseEventType.DEVICE, 'b');
  r.pointer('mouse');
  r.pointer('mouse');
  r.pointer('pen');
  const { task, events } = r.snapshot();
  expect(task).toBe('MOUSE_TARGET');
  expect(events.map((e) => [e.eventType, e.value])).toEqual([
    ['TARGET_SHOWN', '0'], ['MOUSE_DEVICE', 'a'], ['POINTER_TYPE', 'mouse'], ['POINTER_TYPE', 'pen'],
  ]);
  expect(events[0].timestamp).toBeCloseTo(performance.timeOrigin + 12.345, 1);
});
