import { EventType } from './EventType';
import { createEvent, nowMs } from './InteractionEvent';
import { post } from '../services/apiClient';

const FLUSH_THRESHOLD = 50;
const FLUSH_INTERVAL_MS = 5000;
const PAUSE_THRESHOLD_MS = 2000;
const MAX_BATCH_SIZE = 500;      // backend @Size(max = 500)
const MAX_KEEPALIVE_BATCH = 200; // keepalive gövde sınırı 64 KB, güvenli pay
const MAX_SYNC_ATTEMPTS = 3;     // LLD: en fazla 3 deneme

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
    // Sekme kapanınca / arka plana geçince buffer'ı keepalive ile gönder
    this.handlePageHide = () => this.flushOnExit();
    this.handleVisibilityChange = () => {
      if (document.visibilityState === 'hidden') this.flushOnExit();
    };
  }

  startSession(sessionId) {
    this.endSession(); // önceki oturum açık kaldıysa kapat
    this.sessionId = sessionId;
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
    if (event.eventType !== EventType.MOUSE_MOVE) this.detectPause(event.timestamp);
    this.logEvent(event);
  }

  logEvent(event) {
    if (!this.sessionId) return;
    event.sequenceNo = this.sequenceNo++;
    this.eventsBuffer.push(event);
    if (event.eventType !== EventType.MOUSE_MOVE) this.lastEventTime = event.timestamp;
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
    // endSession bizi çağırdıktan hemen sonra sessionId'yi null yapıyor,
    // o yüzden ikisini de şimdi yakalıyoruz.
    const sessionId = this.sessionId;
    const buffer = this.eventsBuffer;

    const send = async () => {
      if (!sessionId || buffer.length === 0) return;
      const batch = buffer.slice(0, MAX_BATCH_SIZE);
      try {
        await post('/api/v1/logs/sync', { sessionID: sessionId, events: batch });
        buffer.splice(0, batch.length);          // sadece başarıda çıkar
        this.syncAttempts = 0;
      } catch (err) {
        this.syncAttempts = (this.syncAttempts ?? 0) + 1;
        if (this.syncAttempts >= MAX_SYNC_ATTEMPTS) {
          console.warn(`[Logger] ${batch.length} olay ${MAX_SYNC_ATTEMPTS} denemede gönderilemedi, bırakılıyor`, err);
          buffer.splice(0, batch.length);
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
    // demesin diye burada da yakalayıp logluyoruz. Await eden (endSession) hatayı yine görür.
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
    post('/api/v1/logs/sync', { sessionID: sessionId, events: batch }, { keepalive: true })
      .then(() => {
        // Sekme geri gelirse aynı olaylar tekrar gönderilmesin
        for (const e of batch) {
          const i = buffer.indexOf(e);
          if (i !== -1) buffer.splice(i, 1);
        }
      })
      .catch((err) => console.warn('[Logger] çıkışta sync başarısız', err));
  }

  // Promise döner: çağıran (TaskView submit) await edebilsin
  async endSession() {
    if (!this.sessionId) return;
    clearInterval(this.timer);
    window.removeEventListener('pagehide', this.handlePageHide);
    document.removeEventListener('visibilitychange', this.handleVisibilityChange);
    const result = this.syncData();
    this.sessionId = null;
    this.lastEventTime = null;
    return result;
  }
}