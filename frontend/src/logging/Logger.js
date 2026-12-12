import { EventType } from './EventType';
import { PAGE_RETURN } from './captureEvents';
import { createEvent, nowMs } from './InteractionEvent';
import { post } from '../services/apiClient';

const FLUSH_THRESHOLD = 50;
const FLUSH_INTERVAL_MS = 5000;
const PAUSE_THRESHOLD_MS = 2000;
const MAX_BATCH_SIZE = 500;      // backend @Size(max = 500)
const MAX_KEEPALIVE_BATCH = 200; // keepalive gövde sınırı 64 KB, güvenli pay
const MAX_SYNC_ATTEMPTS = 3;     // LLD: en fazla 3 deneme

// Varsayılan gönderici. NeuralBank ekranları bankApi.syncEvents verir (mock'ken ağa çıkılmaz).
const postLogs = (body, options) => post('/api/v1/logs/sync', body, options);

// Duraksamayı kesmeyen olaylar: fare hareketi ve sekmeye dönüş bir eylem değildir
function isPassive(event) {
  return event.eventType === EventType.MOUSE_MOVE
    || (event.eventType === EventType.FOCUS && event.value === PAGE_RETURN);
}

// Gönderilenleri kimliğe göre çıkarır. Baştan n tane silmek yanlış olurdu: normal sync sürerken
// flushOnExit aynı olayları çıkarmışsa henüz gönderilmemiş olanlar silinirdi.
function removeSent(buffer, batch) {
  const sent = new Set(batch);
  for (let i = buffer.length - 1; i >= 0; i--) {
    if (sent.has(buffer[i])) buffer.splice(i, 1);
  }
}

let instance = null; // Singleton: sekme başına tek Logger

export class Logger {
  static getInstance() {
    if (!instance) instance = new Logger();
    return instance;
  }

  constructor() {
    this.sessionId = null;
    this.eventsBuffer = [];
    this.sequenceNo = 0;
    this.lastEventTime = null;
    this.timer = null;
    this.send = postLogs;
    // Sekme kapanınca / arka plana geçince buffer'ı keepalive ile gönder
    this.handlePageHide = () => this.flushOnExit();
    this.handleVisibilityChange = () => {
      if (document.visibilityState === 'hidden') this.flushOnExit();
    };
  }

  // send: ({ sessionID, events }, { keepalive }) => Promise
  startSession(sessionId, send = postLogs) {
    // önceki oturum açık kaldıysa kapat
    this.endSession().catch((err) => console.warn('[Logger] önceki oturum gönderilemedi', err));
    this.sessionId = sessionId;
    this.send = send;
    this.syncAttempts = 0;
    this.eventsBuffer = [];
    this.sequenceNo = 0;
    this.lastEventTime = nowMs();
    this.timer = setInterval(() => this.syncData(), FLUSH_INTERVAL_MS);
    window.addEventListener('pagehide', this.handlePageHide);
    document.addEventListener('visibilitychange', this.handleVisibilityChange);
  }

  // Observer: Subject her olayda bunu çağırır
  onInteraction(event) {
    // Duraksama = klavye/tıklama ile eylem yapmama; fare hareketi bunu kesmez
    if (!isPassive(event)) this.detectPause(event.timestamp);
    this.logEvent(event);
  }

  logEvent(event) {
    if (!this.sessionId) return;
    event.sequenceNo = this.sequenceNo++;
    this.eventsBuffer.push(event);
    if (!isPassive(event)) this.lastEventTime = event.timestamp;
    if (this.eventsBuffer.length >= FLUSH_THRESHOLD) this.syncData();
  }

  detectPause(now) {
    if (this.lastEventTime === null) return;
    const gap = now - this.lastEventTime;
    if (gap >= PAUSE_THRESHOLD_MS) {
      this.logEvent(createEvent(EventType.PAUSE, String(gap)));
    }
  }

  syncData() {
    // Gönderim sıradayken oturum kapanabilir ya da değişebilir; o yüzden hepsini şimdi yakalıyoruz.
    const sessionId = this.sessionId;
    const buffer = this.eventsBuffer;
    const post = this.send;

    const send = async () => {
      if (!sessionId || buffer.length === 0) return;
      const batch = buffer.slice(0, MAX_BATCH_SIZE);
      try {
        await post({ sessionID: sessionId, events: batch });
        removeSent(buffer, batch);               // sadece başarıda çıkar
        this.syncAttempts = 0;
      } catch (err) {
        this.syncAttempts = (this.syncAttempts ?? 0) + 1;
        if (this.syncAttempts >= MAX_SYNC_ATTEMPTS) {
          console.warn(`[Logger] ${batch.length} olay ${MAX_SYNC_ATTEMPTS} denemede gönderilemedi, bırakılıyor`, err);
          removeSent(buffer, batch);
          this.syncAttempts = 0;
        }
        throw err;                               // hata yutulmuyor, çağıran görür
      }
    };

    // Gönderimleri sıraya diz: önceki bitmeden yenisi başlamaz.
    const previous = this.syncPromise ?? Promise.resolve();
    const current = previous.catch(() => {}).then(send);
    this.syncPromise = current;

    // Timer'dan gelen çağrıyı kimse await etmiyor; tarayıcı "unhandled rejection"
    // demesin diye burada da yakalayıp logluyoruz.
    current
        .catch((err) => console.warn('[Logger] sync başarısız', err))
        .finally(() => {
          if (this.syncPromise === current) this.syncPromise = null;
        });

    return current;
  }

  // Sayfa kapanırken / gizlenirken: sıraya girmeden, hemen keepalive ile gönder.
  // Aynı olay normal sync ile de gönderilirse sorun yok: backend (session_id, sequence_no)
  // üzerinden idempotent.
  flushOnExit() {
    const sessionId = this.sessionId;
    const buffer = this.eventsBuffer;
    if (!sessionId || buffer.length === 0) return;

    const batch = buffer.slice(0, MAX_KEEPALIVE_BATCH);
    this.send({ sessionID: sessionId, events: batch }, { keepalive: true })
      .then(() => removeSent(buffer, batch)) // sekme geri gelirse aynı olaylar tekrar gönderilmesin
      .catch((err) => console.warn('[Logger] çıkışta sync başarısız', err));
  }

  // Kalan tüm olayları gönderir; çağıran segmenti kapatmadan önce bunu beklemeli. Parça başına en fazla
  // MAX_SYNC_ATTEMPTS deneme; gönderilemezse hata fırlatır.
  async endSession() {
    if (!this.sessionId) return;
    clearInterval(this.timer);
    window.removeEventListener('pagehide', this.handlePageHide);
    document.removeEventListener('visibilitychange', this.handleVisibilityChange);
    const sessionId = this.sessionId;
    const buffer = this.eventsBuffer;
    const send = this.send;
    this.sessionId = null;
    this.lastEventTime = null;

    // Sürmekte olan gönderim bitsin; başarısızsa olayları hâlâ buffer'dadır
    await this.syncPromise?.catch(() => {});
    for (let attempt = 1; buffer.length > 0;) {
      const batch = buffer.slice(0, MAX_BATCH_SIZE);
      try {
        await send({ sessionID: sessionId, events: batch });
        removeSent(buffer, batch);
        attempt = 1;
      } catch (err) {
        if (attempt++ >= MAX_SYNC_ATTEMPTS) throw err;
      }
    }
  }
}
