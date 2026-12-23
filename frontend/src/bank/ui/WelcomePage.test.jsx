// @vitest-environment jsdom
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, expect, test, vi } from 'vitest';
import WelcomePage from './WelcomePage';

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
  await act(async () => root.render(<WelcomePage onStart={vi.fn()} {...props} />));
}

const startButton = () => [...container.querySelectorAll('button')].find((b) => b.textContent === 'Başla');

test('bilgisayarda: oturum sayısı ve süresi yazılı, Başla var', async () => {
  await render({ desktop: true });
  expect(container.textContent).toContain('en az 5 oturumdan');
  expect(container.textContent).toContain('yaklaşık 7 dakika');
  expect(startButton()).toBeTruthy();
});

test('telefon/tablette test başlatılmaz; bağlantı kopyalanabilir', async () => {
  const writeText = vi.fn().mockResolvedValue();
  Object.defineProperty(navigator, 'clipboard', { value: { writeText }, configurable: true });
  await render({ desktop: false });
  expect(startButton()).toBeUndefined();
  expect(container.querySelector('[role="alert"]').textContent).toContain('Bu çalışma bilgisayarda yapılır');
  const copy = [...container.querySelectorAll('button')].find((b) => b.textContent === 'Bağlantıyı kopyala');
  await act(async () => copy.click());
  expect(writeText).toHaveBeenCalledWith(window.location.href);
  expect(copy.textContent).toBe('Kopyalandı');
});
