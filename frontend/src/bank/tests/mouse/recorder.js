// Fare testlerinin olay kaydı. Aşama A: olaylar yalnızca istemcide hazırlanır, sunucuya gönderilmez
// (backend'in olay türleri ve gönderim Aşama B'de). Biçim InteractionEvent'e benzer: { eventType, timestamp, value }.
//
// - Konum değeri "x,y": test alanına göre 0–1 normalize, 4 ondalık (alan 800 px'te ≈ 0,1 px).
// - timestamp: epoch milisaniye, 0,01 ms çözünürlükle (performance.timeOrigin + event.timeStamp). Birleştirilmiş
//   (coalesced) örneklerin her biri kendi zamanını taşır.
// - İlk olay MOUSE_DEVICE: katılımcının seçimi (fare/trackpad), ekran ve pencere boyutu, devicePixelRatio,
//   alanın boyutu. İşaretçi türü (mouse/pen/touch) değiştikçe POINTER_TYPE.

export const MouseEventType = Object.freeze({
  DEVICE: 'MOUSE_DEVICE',        // "choice=mouse;screen=1920x1080;dpr=2;window=1440x900;arena=800x500;arenaPx=800x500"
  POINTER_TYPE: 'POINTER_TYPE',  // PointerEvent.pointerType: mouse | pen | touch
  MOVE: 'POINTER_MOVE',          // "x,y"
  DOWN: 'POINTER_DOWN',          // "x,y" (birincil düğme)
  UP: 'POINTER_UP',              // "x,y"
  TARGET_SHOWN: 'TARGET_SHOWN',  // hedef sırası (0'dan)
  TARGET_HIT: 'TARGET_HIT',      // hedef sırası
  TARGET_MISS: 'TARGET_MISS',    // hedef sırası (hedefin dışına basıldı; hedef yerinde kalır)
  SLIDER_TARGET: 'SLIDER_TARGET',    // "deneme:hedef"
  SLIDER_GRAB: 'SLIDER_GRAB',        // deneme
  SLIDER_RELEASE: 'SLIDER_RELEASE',  // "deneme:bırakılan değer:hedef"
  TRACE_START: 'TRACE_START',
  TRACE_OFF_PATH: 'TRACE_OFF_PATH',  // yoldan uzaklaşma (uyarı gösterildi): ulaşılan ilerleme sırası
  TRACE_BACK: 'TRACE_BACK',          // yola dönüş
  TRACE_RELEASE: 'TRACE_RELEASE',    // bitişten önce bırakıldı: ilerleme sırası
  TRACE_END: 'TRACE_END',
});

export function eventTime(timeStamp) {
  const t = performance.timeOrigin + (timeStamp ?? performance.now());
  return Math.round(t * 100) / 100;
}

// İstemci koordinatı → alana göre 0–1. Alanın ölçüsü yoksa (jsdom) verilen boyut kullanılır.
export function normalize(clientX, clientY, rect, size) {
  const width = rect.width || size.width;
  const height = rect.height || size.height;
  return { x: (clientX - rect.left) / width, y: (clientY - rect.top) / height };
}

export function formatPoint({ x, y }) {
  return `${x.toFixed(4)},${y.toFixed(4)}`;
}

// Tarayıcının bir pointermove'a birleştirdiği yüksek çözünürlüklü örnekler; desteklenmiyorsa olayın kendisi
export function samplesOf(nativeEvent) {
  const list = nativeEvent.getCoalescedEvents?.();
  return list && list.length > 0 ? list : [nativeEvent];
}

export function deviceInfo(choice, size, rect) {
  const screenSize = `${window.screen?.width ?? 0}x${window.screen?.height ?? 0}`;
  return [
    `choice=${choice ?? 'unknown'}`,
    `screen=${screenSize}`,
    `dpr=${window.devicePixelRatio ?? 1}`,
    `window=${window.innerWidth}x${window.innerHeight}`,
    `arena=${size.width}x${size.height}`,
    `arenaPx=${Math.round(rect.width || size.width)}x${Math.round(rect.height || size.height)}`,
  ].join(';');
}

export function createRecorder(task) {
  const events = [];
  let pointerType = null;
  return {
    task,
    events,
    add(eventType, value = null, timeStamp) {
      events.push({ eventType, timestamp: eventTime(timeStamp), value: value === null ? null : String(value) });
    },
    // Bu türden olay yoksa ekler (geliştirmede StrictMode efektleri iki kez çalıştırır)
    once(eventType, value = null, timeStamp) {
      if (!events.some((e) => e.eventType === eventType)) this.add(eventType, value, timeStamp);
    },
    pointer(type, timeStamp) {
      if (type && type !== pointerType) {
        pointerType = type;
        this.add(MouseEventType.POINTER_TYPE, type, timeStamp);
      }
    },
    snapshot() {
      return { task, events: events.slice() };
    },
  };
}
