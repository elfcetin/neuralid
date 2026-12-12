import { EventType } from './EventType.js';
import { createEvent } from './InteractionEvent.js';
import { keyCategory } from './keyCategory.js';

// FOCUS.value: katılımcı başka sekmeden ya da pencereden geri döndü (docs/API.md)
export const PAGE_RETURN = 'page';

const MOUSE_MOVE_INTERVAL_MS = 100;

const FIELD = 'data-nid-field';
const SENSITIVE = 'data-nid-sensitive';

function fieldOf(target) {
  return target?.closest?.(`[${FIELD}]`) ?? null;
}

/**
 * root içindeki etkileşimleri InteractionEvent olarak listener.onInteraction'a verir (Logger ya da
 * EventBuffer). Dönen fonksiyon dinlemeyi bırakır.
 *
 * Gizlilik:
 * - Ham tuş yalnızca data-nid-field taşıyan ve data-nid-sensitive işareti OLMAYAN alanda verilir;
 *   diğer alanlarda değer tuş kategorisidir.
 * - KEY_UP değerini tuşun basıldığı alan belirler: hassas alanda basılıp sonraki alanda bırakılan
 *   tuş (hızlı yazarken Tab'a geçiş) ham olarak çıkmaz.
 * - PASTE yalnızca karakter sayısını taşır.
 *
 * Alan dışındaki (ör. düğmede Enter) basışlar kaydedilmez; yoksa backend onları son alana sayardı.
 */
export function captureEvents(root, listener) {
  const pressed = new Map(); // fiziksel tuş → KEY_UP'ta verilecek değer
  let lastMove = -Infinity;
  let away = false;

  const emit = (type, value) => listener.onInteraction(createEvent(type, value));
  const physicalKey = (e) => e.code || e.key;

  const handlers = {
    keydown(e) {
      const field = fieldOf(e.target);
      if (!field || e.repeat) return; // repeat: basılı tutunca tekrar eden keydown
      const value = field.hasAttribute(SENSITIVE) ? keyCategory(e.key) : e.key;
      pressed.set(physicalKey(e), value);
      const isDeletion = e.key === 'Backspace' || e.key === 'Delete';
      if (isDeletion) emit(EventType.DELETION, null);
      else emit(EventType.KEYSTROKE, value);
    },
    keyup(e) {
      const key = physicalKey(e);
      const value = pressed.get(key);
      if (value === undefined) return; // basışı kaydedilmemiş
      pressed.delete(key);
      emit(EventType.KEY_UP, value);
    },
    focusin(e) {
      const field = fieldOf(e.target);
      if (field) emit(EventType.FOCUS, field.getAttribute(FIELD));
    },
    paste(e) {
      const field = fieldOf(e.target);
      if (!field) return;
      const length = [...(e.clipboardData?.getData('text') ?? '')].length;
      emit(EventType.PASTE, `${field.getAttribute(FIELD)}:${length}`);
    },
    click(e) {
      emit(EventType.MOUSE_CLICK, e.target.id || e.target.tagName);
    },
    mousemove(e) {
      const now = performance.now();
      if (now - lastMove < MOUSE_MOVE_INTERVAL_MS) return;
      lastMove = now;
      // Alana göre koordinat: ekran boyutu/kaydırmadan bağımsız
      const rect = root.getBoundingClientRect();
      emit(EventType.MOUSE_MOVE, `${Math.round(e.clientX - rect.left)},${Math.round(e.clientY - rect.top)}`);
    },
  };

  // Sekme değişiminde hem blur/focus hem visibilitychange gelir: away bayrağı dönüşü bir kez saydırır
  const leave = () => {
    away = true;
    pressed.clear(); // dışarıdayken bırakılan tuşun KEY_UP'ı gelmez
  };
  const comeBack = () => {
    if (!away) return;
    away = false;
    emit(EventType.FOCUS, PAGE_RETURN);
  };
  const handleVisibility = () => (document.visibilityState === 'hidden' ? leave() : comeBack());

  for (const [type, handler] of Object.entries(handlers)) root.addEventListener(type, handler);
  window.addEventListener('blur', leave);
  window.addEventListener('focus', comeBack);
  document.addEventListener('visibilitychange', handleVisibility);

  return () => {
    for (const [type, handler] of Object.entries(handlers)) root.removeEventListener(type, handler);
    window.removeEventListener('blur', leave);
    window.removeEventListener('focus', comeBack);
    document.removeEventListener('visibilitychange', handleVisibility);
  };
}
