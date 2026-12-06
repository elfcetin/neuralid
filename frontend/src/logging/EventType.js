// LLD: EventType { KEYSTROKE, DELETION, PAUSE, MOUSE_CLICK, KEY_UP, MOUSE_MOVE }
export const EventType = Object.freeze({
  KEYSTROKE: 'KEYSTROKE',
  DELETION: 'DELETION',
  PAUSE: 'PAUSE',
  MOUSE_CLICK: 'MOUSE_CLICK',
  KEY_UP: 'KEY_UP',         // dwell time (keydown → keyup) için
  MOUSE_MOVE: 'MOUSE_MOVE', // fare dinamiği için
});
