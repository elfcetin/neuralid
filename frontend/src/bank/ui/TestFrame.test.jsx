// @vitest-environment jsdom
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, expect, test, vi } from 'vitest';
import TestFrame from './TestFrame';

globalThis.IS_REACT_ACT_ENVIRONMENT = true;
let root;
let container;

afterEach(() => {
  act(() => root.unmount());
  container.remove();
});

async function render(props) {
  container = document.createElement('div');
  document.body.append(container);
  root = createRoot(container);
  await act(async () => root.render(
    <TestFrame title="Örnek" instructions={<p>Talimat metni</p>} index={2} total={5} {...props}>
      <input id="answer" />
    </TestFrame>,
  ));
}

const button = (label) => [...container.querySelectorAll('button')].find((b) => b.textContent === label);

test('önce talimat ve "Başla"; başlayınca içerik ve "Devam"', async () => {
  const onStart = vi.fn();
  const onContinue = vi.fn();
  await render({ onStart, onContinue });
  expect(container.textContent).toContain('Test 2/5');
  expect(container.textContent).toContain('1/5 test');
  expect(container.textContent).toContain('Talimat metni');
  expect(container.querySelector('#answer')).toBeNull();
  expect(button('Devam')).toBeUndefined();

  await act(async () => button('Başla').click());
  expect(onStart).toHaveBeenCalledTimes(1);
  expect(container.querySelector('#answer')).not.toBeNull();
  expect(container.textContent).not.toContain('Talimat metni');
  await act(async () => button('Devam').click());
  expect(onContinue).toHaveBeenCalledTimes(1);
});

test('"Devam" canContinue false ya da busy iken kapalı', async () => {
  await render({ canContinue: false });
  await act(async () => button('Başla').click());
  expect(button('Devam').disabled).toBe(true);
  await act(async () => root.render(
    <TestFrame title="Örnek" instructions="x" index={1} total={1} busy><input /></TestFrame>,
  ));
  expect(button('Devam').disabled).toBe(true);
});
