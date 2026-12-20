import ParagraphTest from './tests/ParagraphTest';
import SliderTest from './tests/mouse/SliderTest';
import TargetTest from './tests/mouse/TargetTest';
import TraceTest from './tests/mouse/TraceTest';

// Test bileşenleri: TaskType adı → React bileşeni. Yeni test eklemek = backend'de enum + extractor +
// risk ağırlığı, burada bir bileşen (ve flow.js'te SEGMENT_LABELS'a adı).
//
// Bileşen sözleşmesi: <Test content index total busy onComplete /> — content: segment açılırken
// sunucunun verdiği içerik (task.content; ör. yazılacak paragraf), index/total: bataryadaki sırası.
// Bileşen kendi alanında olayları Logger'a verir (useEventCapture(Logger.getInstance())), bitince
// onComplete() çağırır. Metin alanları data-nid-field="<alan id>" taşır (TextField ekler): FOCUS ve PASTE olayları buna göre yazılır;
// hassas alanlar ayrıca data-nid-sensitive (ham tuş yerine kategori). Segment bileşen açılmadan
// önce açılır, onComplete'ten sonra kapanır.
// Görünüm için bileşen bank/ui/TestFrame.jsx'i kullanır (başlık, talimat, ilerleme, "Başla" / "Devam"):
// <TestFrame … busy={busy} onContinue={onComplete}>…</TestFrame>.

//
// Fare testleri (RECORDS_OWN_EVENTS) Logger'ı kullanmaz: olaylarını kendi kayıtlarında (mouse/recorder.js)
// toplar ve onComplete({ task, events }) ile verir; App segmenti kapatmadan önce bunları gönderir.
// Cihaz seçimi (fare/trackpad) onay ekranında ve ilk fare testinin talimatında.

export const TEST_COMPONENTS = Object.freeze({
  PARAGRAPH: ParagraphTest,
  MOUSE_TARGET: TargetTest,
  MOUSE_SLIDER: SliderTest,
  MOUSE_TRACE: TraceTest,
});

export const RECORDS_OWN_EVENTS = Object.freeze(new Set(['MOUSE_TARGET', 'MOUSE_SLIDER', 'MOUSE_TRACE']));
