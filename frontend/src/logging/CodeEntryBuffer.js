import { EventType } from './EventType.js';
import { createEvent } from './InteractionEvent.js';
import { keyCategory } from './keyCategory.js';

// Backend @Size(max = 500)
export const MAX_BATCH_SIZE = 500;
// Kod en fazla 40 karakter; düzeltmelerle birlikte bile bu sınır yeter, taşarsa kayıt durur
export const MAX_EVENTS = 1000;

// Onay ekranında katılımcı kodunu yazarken olayları tutan küçük tampon (Logger'dan bağımsız:
// o an henüz oturum yok). "Başla"da CODE_ENTRY oturumu açılınca send() ile gönderilir.
// KVKK: değer tuşun kendisi değil kategorisi; kodun kendisi kaydedilmez.
export class CodeEntryBuffer {
  constructor() {
    this.events = [];
  }

  // key: KeyboardEvent.key, repeat: KeyboardEvent.repeat
  keyDown(key, repeat = false) {
    if (repeat) return; // basılı tutunca tekrar eden keydown'ları loglama
    const isDeletion = key === 'Backspace' || key === 'Delete';
    this.push(createEvent(isDeletion ? EventType.DELETION : EventType.KEYSTROKE, isDeletion ? null : keyCategory(key)));
  }

  keyUp(key) {
    this.push(createEvent(EventType.KEY_UP, keyCategory(key)));
  }

  push(event) {
    if (this.events.length >= MAX_EVENTS) return;
    event.sequenceNo = this.events.length;
    this.events.push(event);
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
// post: apiClient.post (testte sahte fonksiyon verilebilir)
export async function sendCodeEntryEvents(sessionId, events, post) {
  for (let i = 0; i < events.length; i += MAX_BATCH_SIZE) {
    await post('/api/v1/logs/sync', { sessionID: sessionId, events: events.slice(i, i + MAX_BATCH_SIZE) });
  }
}
