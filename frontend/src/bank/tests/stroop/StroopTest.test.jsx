// @vitest-environment jsdom
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import StroopTest, { SKIP_PRACTICE_AFTER } from './StroopTest';
import { COLORS, FEEDBACK_MS, FIXATION_MS, PRACTICE, TIMEOUT_MS, TRIALS, stroopWord } from './stroop';

globalThis.IS_REACT_ACT_ENVIRONMENT = true;
let root;
let container;

beforeEach(() => {
  vi.useFakeTimers();
  // requestAnimationFrame: zamanlayıcıyla, bir sonraki "kare"de
  vi.stubGlobal('requestAnimationFrame', (cb) => setTimeout(() => cb(performance.now()), 16));
  vi.stubGlobal('cancelAnimationFrame', (id) => clearTimeout(id));
});

afterEach(() => {
  act(() => root.unmount());
  container.remove();
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

async function render(props) {
  container = document.createElement('div');
  document.body.append(container);
  root = createRoot(container);
  await act(async () => root.render(<StroopTest index={7} total={7} busy={false} {...props} />));
}

const button = (label) => [...container.querySelectorAll('button')].find((b) => b.textContent === label);
const stage = () => container.querySelector('[data-testid="stroop-stage"]');
const advance = (ms) => act(async () => vi.advanceTimersByTime(ms));

function press(code, { repeat = false } = {}) {
  window.dispatchEvent(new KeyboardEvent('keydown', { code, repeat, bubbles: true, cancelable: true }));
  window.dispatchEvent(new KeyboardEvent('keyup', { code, bubbles: true }));
}

const keyFor = (color) => COLORS[color].key;

// Uyaran görünene kadar bekler (fixation + bir kare)
async function untilStimulus() {
  await advance(FIXATION_MS);   // "+" biter, uyaran adımı başlar
  await advance(20);            // uyaranın çizildiği kare (STROOP_STIMULUS)
  expect(stage().dataset.step).toBe('stimulus');
}

test('alıştırma geri bildirimli ve kaydedilmez; asıl denemeler backend biçiminde kaydedilir', async () => {
  const onComplete = vi.fn();
  await render({ onComplete });
  expect(container.textContent).toContain('D');
  await act(async () => button('Başla').click());
  expect(button('Devam').disabled).toBe(true);

  // Alıştırma: ilki yanlış (kelimeye basılır), gerisi doğru
  for (const [i, t] of PRACTICE.entries()) {
    await untilStimulus();
    expect(container.querySelector('[data-testid="stroop-word"]').textContent).toBe(COLORS[t.word].word);
    await act(async () => press(keyFor(i === 0 ? t.word : t.ink)));
    expect(stage().dataset.step).toBe('feedback');
    expect(container.textContent).toContain(i === 0 ? 'Yanlış' : 'Doğru');
    await advance(FEEDBACK_MS);   // her adımın zamanlayıcısı ancak önceki adım çizilince kurulur
    await advance(t.iti);
  }
  expect(container.textContent).toContain('Alıştırma bitti');
  await act(async () => button('Asıl denemelere başla').click());

  // Asıl: ilki süre dolar, ikincide basılı tutulan tuşun tekrarı yok sayılır, gerisi doğru
  for (const [i, t] of TRIALS.entries()) {
    await untilStimulus();
    if (i === 0) {
      await advance(TIMEOUT_MS);
    } else {
      await act(async () => {
        press(keyFor(t.ink));
        if (i === 1) press(keyFor(t.word), { repeat: true });
      });
    }
    expect(stage().dataset.step).toBe('iti');
    await advance(t.iti);
  }
  expect(container.textContent).toContain('Tamamlandı');
  await act(async () => button('Devam').click());

  const { task, events } = onComplete.mock.calls[0][0];
  expect(task).toBe('STROOP');
  const of = (type) => events.filter((e) => e.eventType === type).map((e) => e.value);
  // Alıştırma (P) hiç kaydedilmez: yalnızca asıl denemeler sunucuya gider
  expect(events.some((e) => typeof e.value === 'string' && e.value.startsWith('P:'))).toBe(false);
  expect(of('STROOP_STIMULUS')).toHaveLength(TRIALS.length);
  expect(of('STROOP_STIMULUS')[0]).toBe(`T:0:${TRIALS[0].word}:${TRIALS[0].ink}`);
  expect(of('STROOP_TIMEOUT')).toEqual(['T:0']);
  const responses = of('STROOP_RESPONSE');
  expect(responses).toHaveLength(TRIALS.length - 1);
  expect(responses.every((r) => r.startsWith('T:') && r.endsWith(':1'))).toBe(true);
  // Alıştırmanın tuşları da yok; tekrarlanan tuş ne KEYSTROKE ne cevap; her basışın bırakışı var
  expect(of('KEYSTROKE')).toHaveLength(TRIALS.length - 1);
  expect(of('KEY_UP').length).toBeGreaterThanOrEqual(of('KEYSTROKE').length);
  // Her cevaptan hemen önce o tuşun basışı (sunucu cevap tuşunu böyle bulur)
  const idx = events.findIndex((e) => e.eventType === 'STROOP_RESPONSE');
  expect(events[idx - 1]).toMatchObject({ eventType: 'KEYSTROKE', value: keyFor(TRIALS[1].ink) });
});

test('uyaran çizilmeden basılan tuş cevap sayılmaz', async () => {
  await render({ onComplete: vi.fn() });
  await act(async () => button('Başla').click());
  await advance(FIXATION_MS - 100);
  await act(async () => press(keyFor(PRACTICE[0].ink)));      // "+" ekrandayken
  expect(stage().dataset.step).toBe('fixation');
  await advance(100);
  await advance(20);
  await act(async () => press(keyFor(PRACTICE[0].ink)));
  expect(container.textContent).toContain('Doğru');
});

test('İngilizce içerik: kelimeler İngilizce, kayıt biçimi aynı', async () => {
  await render({ onComplete: vi.fn(), language: 'en' });
  await act(async () => button('Başla').click());
  await untilStimulus();
  const word = container.querySelector('[data-testid="stroop-word"]').textContent;
  expect(word).toBe(stroopWord(PRACTICE[0].word, 'en'));
  expect(['RED', 'GREEN', 'BLUE', 'YELLOW']).toContain(word);
});

test('daha önce yapan: "Başla" doğrudan asıl denemelere; "Önce alıştırma yap" alıştırmayla başlatır', async () => {
  await render({ onComplete: vi.fn(), seenBefore: true });
  expect(container.textContent).toContain('Bu testi daha önce yaptınız');
  expect(container.querySelector('input[type="checkbox"]')).toBeNull();   // soru yok, kutu yok
  await act(async () => button('Başla').click());
  await untilStimulus();
  expect(container.textContent).toContain(`Deneme 1/${TRIALS.length}`);
  expect(container.textContent).not.toContain('Alıştırma');
  act(() => root.unmount());
  container.remove();

  await render({ onComplete: vi.fn(), seenBefore: true });
  await act(async () => button('Önce alıştırma yap').click());
  await untilStimulus();
  expect(container.textContent).toContain(`Alıştırma 1/${PRACTICE.length}`);
});

test('ilk sefer: alıştırma kendiliğinden başlar, "Önce alıştırma yap" düğmesi yok', async () => {
  await render({ onComplete: vi.fn() });
  expect(button('Önce alıştırma yap')).toBeUndefined();
  expect(container.textContent).toContain('Önce kısa bir alıştırma var');
  expect(container.textContent).toContain(`${SKIP_PRACTICE_AFTER}. denemeden sonra geçebilirsiniz`);
});

test('"Alıştırmayı geç" 5. denemeden sonra açılır; basınca ara ekrana, alıştırma kaydedilmez', async () => {
  const onComplete = vi.fn();
  await render({ onComplete });
  await act(async () => button('Başla').click());
  for (const [i, t] of PRACTICE.slice(0, SKIP_PRACTICE_AFTER).entries()) {
    await untilStimulus();
    expect(button('Alıştırmayı geç').disabled).toBe(true);
    await act(async () => press(keyFor(t.ink)));
    await advance(FEEDBACK_MS);
    await advance(t.iti);
    if (i === SKIP_PRACTICE_AFTER - 1) break;
  }
  expect(container.textContent).toContain(`Alıştırma ${SKIP_PRACTICE_AFTER + 1}/${PRACTICE.length}`);
  expect(button('Alıştırmayı geç').disabled).toBe(false);
  await act(async () => button('Alıştırmayı geç').click());
  expect(container.textContent).toContain('Alıştırma bitti');
  await act(async () => button('Asıl denemelere başla').click());
  await untilStimulus();
  expect(container.textContent).toContain(`Deneme 1/${TRIALS.length}`);
  expect(button('Alıştırmayı geç')).toBeUndefined();
});
