import { EventType } from './EventType.js';

// Backend @Size(max = 500)
export const MAX_BATCH_SIZE = 500;
// Taşarsa kayıt durur. Fare hareketi (saniyede en çok 10) tamponu doldurup tuş olaylarını dışarıda
// bırakmasın diye ondan sonrası için yer ayrılır.
export const MAX_EVENTS = 5000;
export const MAX_EVENTS_WITH_MOVES = 4000;

// Oturum açılmadan önceki olayları tutan tampon (ör. giriş ekranı: segment ancak giriş başarılı
// olunca açılır). Logger ile aynı onInteraction arayüzü; olayları captureEvents üretir. PAUSE
// yazmaz: giriş özellikleri duraksamayı basış zamanlarından hesaplar.
export class EventBuffer {
  constructor() {
    this.events = [];
  }

  onInteraction(event) {
    const limit = event.eventType === EventType.MOUSE_MOVE ? MAX_EVENTS_WITH_MOVES : MAX_EVENTS;
    if (this.events.length >= limit) return;
    this.events.push({ ...event, sequenceNo: this.events.length });
  }

  // Gönderilecek kopya (tampon sonradan değişse de etkilenmez)
  snapshot() {
    return this.events.map((e) => ({ ...e }));
  }

  clear() {
    this.events = [];
  }
}

// Olayları oturuma ≤ MAX_BATCH_SIZE'lık parçalar hâlinde, sırayla gönderir.
// send: Logger'daki ile aynı gönderici, ({ sessionID, events }) => Promise
export async function sendBufferedEvents(sessionId, events, send) {
  for (let i = 0; i < events.length; i += MAX_BATCH_SIZE) {
    await send({ sessionID: sessionId, events: events.slice(i, i + MAX_BATCH_SIZE) });
  }
}
