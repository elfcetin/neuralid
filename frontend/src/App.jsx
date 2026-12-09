import { useRef, useState } from 'react';
import { getCodeEntryTask, getNextTasks } from './services/taskService';
import { abandonTask, startTask, submitAnswer } from './services/userSessionService';
import { post } from './services/apiClient';
import { sendCodeEntryEvents } from './logging/CodeEntryBuffer';
import { participantUserId } from './services/participantId';
import { pollVerification } from './services/verificationService';
import { applyVerification } from './services/verificationResult';
import { Logger } from './logging/Logger';
import ConsentScreen from './ui/ConsentScreen';
import TaskView from './ui/TaskView';
import VerificationResults from './ui/VerificationResults';

// Demo modu: URL'de ?demo=1 varsa açık. Sayfa yüklenirken bir kez okunur, sonra değişmez.
// Kapalıyken doğrulama isteği atılmaz ve bitişte normal teşekkür ekranı gösterilir.
const DEMO_MODE = new URLSearchParams(window.location.search).get('demo') === '1';

// CODE_ENTRY oturumunun cevabı: kodun kendisi gönderilmez
const CODE_ENTRY_ANSWER = 'DONE';

function App() {
  // { code, userId } — yalnızca bellekte; null = onay ekranı.
  // userId = UUID v5(kod): aynı kod her cihazda aynı kimliği verir.
  const [participant, setParticipant] = useState(null);
  const [tasks, setTasks] = useState(null);
  const [currentIndex, setCurrentIndex] = useState(0);
  const [sessionId, setSessionId] = useState(null);
  const [finished, setFinished] = useState(false);
  const [error, setError] = useState(null);
  // Yalnızca demo modunda: gönderilen her görevin doğrulama durumu, sırasıyla (1 = kod girişi).
  // [{ sessionId, order, taskType, entry: { state: 'pending'|'done'|'failed', result? } }]
  const [verifications, setVerifications] = useState([]);
  // "Değiştir" ile her yeni katılımcıda artar. Önceki katılımcıdan kalan
  // (hâlâ süren) istekler sonuçlandığında state'e yazmasın diye kontrol edilir.
  const [runId, setRunId] = useState(0);
  const runRef = useRef(0);

  // Session'lar effect'te değil, olay fonksiyonlarında açılıyor:
  // StrictMode effect'leri iki kez çalıştırır, bu da çift oturum açardı.
  // Akış: kod girişi (CODE_ENTRY) oturumu → tasks/next'in verdiği tur
  // (TYPING, LOGIC ×2, MATH ×2, PUZZLE ×2, MOUSE). "Görev X / Y" sayacı bu listenin uzunluğundan gelir.
  async function handleAccept(code, codeEntryEvents) {
    const run = runRef.current;
    const userId = participantUserId(code);
    setParticipant({ code, userId });
    try {
      const [codeTask, list] = await Promise.all([getCodeEntryTask(), getNextTasks(userId)]);
      if (run !== runRef.current) return;
      if (!list?.length) {
        setError('Gösterilecek görev bulunamadı.');
        return;
      }
      // İlk görevden önce bitmeli: ikisi aynı anda açılırsa katılımcı kaydı iki kez oluşturulmaya çalışılır
      await recordCodeEntry(codeTask, userId, codeEntryEvents, run);
      if (run !== runRef.current) return;
      setTasks(list);
      const id = await startTask(list[0].taskId, userId);
      if (run !== runRef.current) return discardSession(id);
      setSessionId(id);
    } catch (err) {
      if (run === runRef.current) setError(err.message);
    }
  }

  async function handleSubmitted() {
    if (runId !== runRef.current) return; // katılımcı değişmiş, eski görevin cevabı
    if (DEMO_MODE) trackVerification(sessionId, currentIndex + 2, tasks[currentIndex].taskType);
    const next = currentIndex + 1;
    if (next >= tasks.length) {
      setFinished(true);
      return;
    }
    setSessionId(null);
    setCurrentIndex(next);
    try {
      const id = await startTask(tasks[next].taskId, participant.userId);
      if (runId !== runRef.current) return discardSession(id);
      setSessionId(id);
    } catch (err) {
      if (runId === runRef.current) setError(err.message);
    }
  }

  // Kod girişi tamponunu CODE_ENTRY oturumuna gönderip oturumu hemen kapatır.
  // Başarısız olursa yalnızca uyarı loglanır; görevler yine başlar.
  async function recordCodeEntry(codeTask, userId, events, run) {
    let id = null;
    try {
      id = await startTask(codeTask.taskId, userId);
      if (run !== runRef.current) return discardSession(id);
      await sendCodeEntryEvents(id, events ?? [], post);
      await submitAnswer(id, CODE_ENTRY_ANSWER);
      if (DEMO_MODE && run === runRef.current) trackVerification(id, 1, codeTask.taskType);
    } catch (err) {
      console.warn('[App] kod girişi kaydedilemedi', err);
      if (id) discardSession(id); // gönderilmediyse bırak; gönderildiyse backend 409 döner, sorun değil
    }
  }

  // Demo: gönderilen oturumun doğrulamasını arka planda sorgular; akışı bekletmez.
  // Katılımcı değişirse sorgu durur ve sonuç eski katılımcının tablosuna yazılmaz.
  function trackVerification(id, order, taskType) {
    const run = runRef.current;
    setVerifications((prev) => [...prev, { sessionId: id, order, taskType, entry: { state: 'pending' } }]);
    pollVerification(id, { isCancelled: () => run !== runRef.current }).then((result) => {
      if (run !== runRef.current) return;
      const entry = result ? { state: 'done', result } : { state: 'failed' };
      setVerifications((prev) => applyVerification(prev, id, entry));
    });
  }

  // Katılımcı değiştikten sonra açılan (artık kimsenin kullanmayacağı) oturumu bırak
  function discardSession(id) {
    abandonTask(id).catch((err) => console.warn('[App] oturum bırakılamadı', id, err));
  }

  function handleChangeParticipant() {
    // Açık oturumu kapat: önce buffer'daki loglar gönderilsin, sonra oturum bırakılsın.
    // Sıra önemli: backend ABANDONED oturuma log kabul etmez (409), bu yüzden abandon
    // ancak sync bittikten sonra gider. Ekran beklemeden sıfırlanır; temizlik arka planda.
    // Hata olursa loglanır, akış durmaz.
    const openSessionId = finished ? null : sessionId; // bitmişse son oturum zaten gönderildi
    Promise.resolve(Logger.getInstance().endSession())
      .catch((err) => console.warn('[App] katılımcı değişirken log sync başarısız', err))
      .then(() => openSessionId && abandonTask(openSessionId))
      .catch((err) => console.warn('[App] oturum bırakılamadı', openSessionId, err));

    runRef.current += 1;
    setRunId(runRef.current);
    setParticipant(null);
    setTasks(null);
    setCurrentIndex(0);
    setSessionId(null);
    setFinished(false);
    setError(null);
    setVerifications([]);
  }

  let content;
  if (!participant) {
    content = <ConsentScreen onAccept={handleAccept} />;
  } else if (error) {
    content = <p className="status status-error" role="alert">Hata: {error}</p>;
  } else if (finished && DEMO_MODE) {
    content = <VerificationResults participantCode={participant.code} rows={verifications} />;
  } else if (finished) {
    content = (
      <p className="status status-success" role="status">
        Tüm görevler tamamlandı. Katılımınız için teşekkürler.
      </p>
    );
  } else if (!tasks || !sessionId) {
    content = <p className="status" role="status">Yükleniyor...</p>;
  } else {
    content = (
      <TaskView
        key={sessionId}
        task={tasks[currentIndex]}
        sessionId={sessionId}
        current={currentIndex + 1}
        total={tasks.length}
        onSubmitted={handleSubmitted}
      />
    );
  }

  return (
    <main className="page">
      <header className="site-header">
        <h1>NeuralID</h1>
        {participant && (
          <p className="participant-badge">
            Katılımcı: <strong>{participant.code}</strong>
            <span aria-hidden="true"> · </span>
            <button type="button" className="btn-link" onClick={handleChangeParticipant}>
              Değiştir
            </button>
          </p>
        )}
      </header>
      <div className="card">{content}</div>
    </main>
  );
}

export default App;
