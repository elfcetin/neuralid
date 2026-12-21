// LLD: EventType { KEYSTROKE, DELETION, PAUSE, MOUSE_CLICK, KEY_UP, MOUSE_MOVE, MOUSE_DOWN, MOUSE_UP, FOCUS, PASTE }
export const EventType = Object.freeze({
  KEYSTROKE: 'KEYSTROKE',
  DELETION: 'DELETION',
  PAUSE: 'PAUSE',
  MOUSE_CLICK: 'MOUSE_CLICK',
  KEY_UP: 'KEY_UP',         // dwell time (keydown → keyup) için
  MOUSE_MOVE: 'MOUSE_MOVE', // fare dinamiği için
  MOUSE_DOWN: 'MOUSE_DOWN', // fare testi slider'ı: sürükleme başı ("x,y")
  MOUSE_UP: 'MOUSE_UP',     // fare testi slider'ı: sürükleme sonu ("x,y")
  FOCUS: 'FOCUS',           // alan id'si; sekmeye/pencereye dönüşte "page"
  PASTE: 'PASTE',           // "<alan>:<karakter sayısı>"; içerik asla kaydedilmez
});
