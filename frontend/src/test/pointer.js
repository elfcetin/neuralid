// Fare testleri için işaretçi olayları (jsdom'da alanın ölçüsü 0'dır; bileşen o zaman alan boyutunu kullanır,
// yani clientX/clientY doğrudan alan pikselidir).
function pointer(type, el, x, y, init = {}) {
  const event = new PointerEvent(type, {
    clientX: x, clientY: y, button: 0, buttons: type === 'pointerup' ? 0 : 1,
    pointerId: 1, pointerType: 'mouse', bubbles: true, cancelable: true, ...init,
  });
  if (init.coalesced) Object.defineProperty(event, 'getCoalescedEvents', { value: () => init.coalesced });
  el.dispatchEvent(event);
}

export const pointerDown = (el, x, y, init) => pointer('pointerdown', el, x, y, init);
export const pointerMove = (el, x, y, init) => pointer('pointermove', el, x, y, init);
export const pointerUp = (el, x, y, init) => pointer('pointerup', el, x, y, init);

// a'dan b'ye düz çizgide n adım sürükleme hareketi
export function moveAlong(el, a, b, steps = 10) {
  for (let i = 1; i <= steps; i++) {
    pointerMove(el, a.x + ((b.x - a.x) * i) / steps, a.y + ((b.y - a.y) * i) / steps);
  }
}
