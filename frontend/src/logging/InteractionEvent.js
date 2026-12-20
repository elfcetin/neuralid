// Epoch milisaniye (LLD: performance.timeOrigin + performance.now())
export function nowMs() {
  return Math.round(performance.timeOrigin + performance.now());
}

// LLD: InteractionEvent { eventType, timestamp, value, sequenceNo, code? }. code: tuş olaylarında
// KeyboardEvent.code (fiziksel tuş, ör. "Digit7", "Numpad7"); yalnızca hassas olmayan alanlarda verilir.
export function createEvent(eventType, value = null, code = null) {
  const event = { eventType, timestamp: nowMs(), value, sequenceNo: null };
  if (code) event.code = code;
  return event;
}
