import ParagraphTest from './tests/ParagraphTest';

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

export const TEST_COMPONENTS = Object.freeze({
  PARAGRAPH: ParagraphTest,
});
