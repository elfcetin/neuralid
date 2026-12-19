// @vitest-environment jsdom
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import { moveAlong, pointerDown, pointerMove, pointerUp } from '../../../test/pointer';
import SliderTest from './SliderTest';
import TargetTest from './TargetTest';
import TraceTest from './TraceTest';
import { SLIDER, SLIDER_TARGETS, TARGETS, TRACE_PATH, sliderX } from './mouse';

globalThis.IS_REACT_ACT_ENVIRONMENT = true;
let root;
let container;

beforeEach(() => {
  window.sessionStorage.clear();
  window.innerWidth = 1280;
  window.innerHeight = 800;
});

afterEach(() => {
  act(() => root.unmount());
  container.remove();
});

async function render(element) {
  container = document.createElement('div');
  document.body.append(container);
  root = createRoot(container);
  await act(async () => root.render(element));
}

const button = (label) => [...container.querySelectorAll('button')].find((b) => b.textContent === label);
const arena = () => container.querySelector('.mouse-arena');
const text = () => container.textContent;
const act$ = (fn) => act(async () => fn());
const types = (rec) => rec.events.map((e) => e.eventType);
const count = (rec, type) => rec.events.filter((e) => e.eventType === type).length;

test('ilk fare testi: cihaz seçilmeden "Başla" kapalı; seçim hatırlanır ve kayda yazılır', async () => {
  const onComplete = vi.fn();
  await render(<TargetTest index={1} total={3} onComplete={onComplete} />);
  expect(text()).toContain('Fare mi, trackpad mi kullanıyorsunuz?');
  expect(text()).toContain('Her oturumda aynı cihazı kullanın.');
  expect(button('Başla').disabled).toBe(true);

  await act$(() => container.querySelector('#MOUSE_TARGET-device-trackpad').click());
  expect(window.sessionStorage.getItem('neuralid.inputDevice')).toBe('trackpad');
  await act$(() => button('Başla').click());
  expect(arena().style.width).toBe('800px');
  expect(arena().style.height).toBe('500px');

  // Hedefler sırayla: biri ıskalanır, sonra hepsine basılır
  await act$(() => pointerDown(arena(), 10, 10));
  await act$(() => pointerUp(arena(), 10, 10));
  for (const [i, t] of TARGETS.entries()) {
    expect(Number(container.querySelector('[data-testid="mouse-target"]').dataset.index)).toBe(i);
    expect(button('Devam').disabled).toBe(true);
    await act$(() => pointerMove(arena(), t.x - 5, t.y, {
      coalesced: [{ clientX: t.x - 9, clientY: t.y, timeStamp: 1 }, { clientX: t.x - 5, clientY: t.y, timeStamp: 2 }],
    }));
    await act$(() => pointerDown(arena(), t.x + t.d / 2 - 1, t.y));
    await act$(() => pointerUp(arena(), t.x, t.y));
  }
  expect(container.querySelector('[data-testid="mouse-target"]')).toBeNull();
  expect(text()).toContain('Tamamlandı');
  await act$(() => button('Devam').click());

  const rec = onComplete.mock.calls[0][0];
  expect(rec.task).toBe('MOUSE_TARGET');
  expect(rec.events[0].eventType).toBe('MOUSE_DEVICE');
  expect(rec.events[0].value).toMatch(/^choice=trackpad;screen=\d+x\d+;dpr=[\d.]+;window=1280x800;arena=800x500/);
  expect(types(rec).slice(1, 4)).toEqual(['TARGET_SHOWN', 'POINTER_TYPE', 'POINTER_DOWN']);
  expect(count(rec, 'TARGET_MISS')).toBe(1);
  expect(count(rec, 'TARGET_HIT')).toBe(15);
  expect(count(rec, 'TARGET_SHOWN')).toBe(15);
  expect(count(rec, 'POINTER_MOVE')).toBe(30);                    // birleştirilmiş örneklerin hepsi
  const down = rec.events.find((e) => e.eventType === 'POINTER_DOWN');
  expect(down.value).toBe('0.0125,0.0200');                       // alana göre normalize
});

test('cihaz onay ekranında seçildiyse fare testinde hazır gelir', async () => {
  window.sessionStorage.setItem('neuralid.inputDevice', 'mouse');
  await render(<TargetTest onComplete={vi.fn()} />);
  expect(container.querySelector('#MOUSE_TARGET-device-mouse').checked).toBe(true);
  expect(button('Başla').disabled).toBe(false);
});

test('pencere küçükse uyarı; büyütülünce alan açılır', async () => {
  window.innerWidth = 700;
  await render(<SliderTest onComplete={vi.fn()} />);
  expect(container.querySelector('[role="alert"]').textContent).toContain('900×620');
  await act$(() => button('Başla').click());
  expect(arena()).toBeNull();

  window.innerWidth = 1200;
  await act$(() => window.dispatchEvent(new Event('resize')));
  expect(arena()).not.toBeNull();
  expect(container.querySelector('[role="alert"]')).toBeNull();
});

test('slider: hedef değer yazar, tutamaç sürüklenip bırakılır; 5 denemede biter', async () => {
  const onComplete = vi.fn();
  await render(<SliderTest onComplete={onComplete} />);
  expect(text()).not.toContain('Fare mi, trackpad mi');           // yalnızca ilk fare testinde
  await act$(() => button('Başla').click());
  const thumbY = SLIDER.y;

  // Tutamaç dışına basmak sürüklemez
  await act$(() => pointerDown(arena(), 400, thumbY));
  await act$(() => pointerMove(arena(), 450, thumbY));
  expect(container.querySelector('[data-testid="slider-value"]').textContent).toBe('0');
  await act$(() => pointerUp(arena(), 450, thumbY));

  const released = [];
  for (const [i, target] of SLIDER_TARGETS.entries()) {
    expect(container.querySelector('[data-testid="slider-target"]').textContent).toBe(`Hedef değer: ${target}`);
    expect(text()).toContain(`Deneme ${i + 1}/5`);
    const start = { x: sliderX(0) + 4, y: thumbY };                // tutamacın biraz sağından tutuldu
    const end = { x: sliderX(target + (i === 0 ? 2 : 0)) + 4, y: thumbY + 3 };
    await act$(() => pointerDown(arena(), start.x, start.y));
    await act$(() => moveAlong(arena(), start, end, 8));
    expect(container.querySelector('[data-testid="slider-thumb"]').getAttribute('aria-valuenow'))
      .toBe(String(target + (i === 0 ? 2 : 0)));
    await act$(() => pointerUp(arena(), end.x, end.y));
    released.push(target + (i === 0 ? 2 : 0));
  }
  expect(text()).toContain('Tamamlandı');
  await act$(() => button('Devam').click());

  const rec = onComplete.mock.calls[0][0];
  expect(rec.task).toBe('MOUSE_SLIDER');
  expect(rec.events.filter((e) => e.eventType === 'SLIDER_RELEASE').map((e) => e.value))
    .toEqual(released.map((v, i) => `${i}:${v}:${SLIDER_TARGETS[i]}`));
  expect(rec.events.filter((e) => e.eventType === 'SLIDER_TARGET').map((e) => e.value))
    .toEqual(SLIDER_TARGETS.map((t, i) => `${i}:${t}`));
  expect(count(rec, 'SLIDER_GRAB')).toBe(5);
});

test('çizgi takibi: başlangıçtan bitişe; sapınca nazik uyarı, erken bırakınca kaldığı yerden devam', async () => {
  const onComplete = vi.fn();
  await render(<TraceTest onComplete={onComplete} />);
  await act$(() => button('Başla').click());
  expect(button('Devam').disabled).toBe(true);

  // Başlangıç dışında basmak başlatmaz
  await act$(() => pointerDown(arena(), 400, 50));
  await act$(() => pointerUp(arena(), 400, 50));
  expect(text()).toContain('“Başla” dairesinin üstüne basın');

  const path = TRACE_PATH;
  await act$(() => pointerDown(arena(), path[0].x, path[0].y));
  for (const p of path.slice(1, 70)) await act$(() => pointerMove(arena(), p.x, p.y + 8));
  // Yoldan uzaklaşma: uyarı, test sürer
  await act$(() => pointerMove(arena(), path[69].x, path[69].y - 150));
  expect(container.querySelector('.mouse-off-path').textContent).toContain('Yoldan biraz uzaklaştınız');
  await act$(() => pointerMove(arena(), path[69].x, path[69].y));
  expect(container.querySelector('.mouse-off-path')).toBeNull();
  // Erken bırakma
  await act$(() => pointerUp(arena(), path[69].x, path[69].y));
  expect(text()).toContain('Bitişe varmadan bıraktınız');
  expect(button('Devam').disabled).toBe(true);
  // Başlangıçtan yeniden başlanamaz; koyu çizginin ucundan devam
  await act$(() => pointerDown(arena(), path[0].x, path[0].y));
  expect(text()).toContain('Koyu çizginin ucuna basılı tutun');
  await act$(() => pointerUp(arena(), path[0].x, path[0].y));
  await act$(() => pointerDown(arena(), path[69].x, path[69].y));
  for (const p of path.slice(70)) await act$(() => pointerMove(arena(), p.x, p.y));
  expect(text()).toContain('Tamamlandı');
  await act$(() => pointerUp(arena(), path.at(-1).x, path.at(-1).y));
  await act$(() => button('Devam').click());

  const rec = onComplete.mock.calls[0][0];
  const marks = rec.events.filter((e) => e.eventType.startsWith('TRACE_')).map((e) => e.eventType);
  expect(marks).toEqual(['TRACE_START', 'TRACE_OFF_PATH', 'TRACE_BACK', 'TRACE_RELEASE', 'TRACE_START', 'TRACE_END']);
  // Bırakılan yer: ulaşılan en ileri yol örneği (son noktaya en yakın örnek 69 ya da 70)
  expect(Number(rec.events.find((e) => e.eventType === 'TRACE_RELEASE').value)).toBeGreaterThanOrEqual(69);
});
