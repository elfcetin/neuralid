import { useEffect, useRef } from 'react';
import { captureEvents } from './captureEvents.js';

// Dönen ref'in bağlandığı elemanın içindeki etkileşimleri listener'a (Logger ya da EventBuffer) verir.
// listener render'lar arasında aynı nesne olmalı.
export function useEventCapture(listener) {
  const ref = useRef(null);
  useEffect(() => captureEvents(ref.current, listener), [listener]);
  return ref;
}
