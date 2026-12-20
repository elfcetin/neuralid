import { expect, test } from 'vitest';
import {
  ARENA, SLIDER, SLIDER_TARGETS, TARGETS, TRACE, TRACE_CONTROL, TRACE_PATH, distance, distanceToPath, fittsId,
  isHit, sliderValue, sliderX, traceDone, traceStep, tracePath,
} from './mouse';

test('hedefler herkes için aynı: 10 daire, ilki ortada, hepsi alanın içinde', () => {
  expect(TARGETS).toHaveLength(10);
  expect(TARGETS[0]).toEqual({ x: 400, y: 250, d: 48 });
  expect(TARGETS[9]).toEqual({ x: 736, y: 442, d: 44 });
  for (const t of TARGETS) {
    expect(t.x - t.d / 2).toBeGreaterThanOrEqual(0);
    expect(t.x + t.d / 2).toBeLessThanOrEqual(ARENA.width);
    expect(t.y - t.d / 2).toBeGreaterThanOrEqual(0);
    expect(t.y + t.d / 2).toBeLessThanOrEqual(ARENA.height);
  }
  expect(Object.isFrozen(TARGETS) && Object.isFrozen(TARGETS[3])).toBe(true);
});

test('hedefler farklı Fitts zorluklarında: uzaklık ve çap değişir', () => {
  const ids = TARGETS.slice(1).map((t, i) => fittsId(distance(TARGETS[i], t), t.d));
  const distances = TARGETS.slice(1).map((t, i) => Math.round(distance(TARGETS[i], t) / 10) * 10);
  expect(new Set(distances)).toEqual(new Set([140, 200, 260, 320, 380]));
  expect(new Set(TARGETS.map((t) => t.d)).size).toBeGreaterThanOrEqual(5);
  expect(Math.min(...ids)).toBeLessThan(2);
  expect(Math.max(...ids)).toBeGreaterThan(3.8);
});

test('isabet: merkeze uzaklık yarıçap içinde', () => {
  const t = { x: 100, y: 100, d: 40 };
  expect(isHit({ x: 120, y: 100 }, t)).toBe(true);
  expect(isHit({ x: 121, y: 100 }, t)).toBe(false);
});

test('slider: 3 sabit hedef (düzen 2); konum ↔ değer, uçlarda sınırlı', () => {
  expect(SLIDER_TARGETS).toEqual([79, 39, 60]);
  for (const v of [0, 27, 50, 79, 100]) expect(sliderValue(sliderX(v))).toBe(v);
  expect(sliderValue(SLIDER.trackLeft - 50)).toBe(0);
  expect(sliderValue(SLIDER.trackRight + 50)).toBe(100);
});

test('çizgi yolu sabit: kontrol noktalarından geçer, alanın içinde kalır', () => {
  expect(TRACE_PATH).toHaveLength((TRACE_CONTROL.length - 1) * TRACE.samplesPerSegment + 1);
  expect(TRACE_PATH[0]).toEqual({ x: 70, y: 400 });
  expect(TRACE_PATH.at(-1)).toEqual({ x: 730, y: 110 });
  for (const [x, y] of TRACE_CONTROL) expect(distanceToPath({ x, y })).toBeLessThan(1e-9);
  for (const p of TRACE_PATH) {
    expect(p.x).toBeGreaterThan(TRACE.band);
    expect(p.x).toBeLessThan(ARENA.width - TRACE.band);
    expect(p.y).toBeGreaterThan(TRACE.band);
    expect(p.y).toBeLessThan(ARENA.height - TRACE.band);
  }
  expect(tracePath()).toEqual(TRACE_PATH);
});

test('çizgi takibi: yol boyunca ilerler, kestirme sayılmaz, uzaklaşınca uyarı', () => {
  let progress = 0;
  for (const p of TRACE_PATH.slice(1, 60)) progress = traceStep({ x: p.x + 10, y: p.y }, progress).progress;
  expect(progress).toBeGreaterThanOrEqual(57);

  const jump = traceStep(TRACE_PATH.at(-1), progress);           // bitişe kestirme
  expect(jump.progress).toBe(progress);
  expect(traceDone(jump.progress)).toBe(false);

  const far = traceStep({ x: TRACE_PATH[progress].x, y: TRACE_PATH[progress].y - 120 }, progress);
  expect(far).toMatchObject({ progress, off: true });
  expect(traceStep(TRACE_PATH[progress], progress).off).toBe(false);
  expect(traceDone(TRACE_PATH.length - 2)).toBe(true);
});
