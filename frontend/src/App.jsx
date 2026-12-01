import { useState } from 'react';
import { listTasks } from './services/taskService';
import { startTask } from './services/userSessionService';
import ConsentScreen from './ui/ConsentScreen';
import TaskView from './ui/TaskView';

function App() {
  const [consentGiven, setConsentGiven] = useState(false);
  const [tasks, setTasks] = useState(null);
  const [currentIndex, setCurrentIndex] = useState(0);
  const [sessionId, setSessionId] = useState(null);
  const [finished, setFinished] = useState(false);
  const [error, setError] = useState(null);

  // Session'lar effect'te değil, olay fonksiyonlarında açılıyor:
  // StrictMode effect'leri iki kez çalıştırır, bu da çift oturum açardı.
  async function handleAccept() {
    setConsentGiven(true);
    try {
      const list = await listTasks();
      if (!list?.length) {
        setError('Gösterilecek görev bulunamadı.');
        return;
      }
      setTasks(list);
      setSessionId(await startTask(list[0].taskId));
    } catch (err) {
      setError(err.message);
    }
  }

  async function handleSubmitted() {
    const next = currentIndex + 1;
    if (next >= tasks.length) {
      setFinished(true);
      return;
    }
    setSessionId(null);
    setCurrentIndex(next);
    try {
      setSessionId(await startTask(tasks[next].taskId));
    } catch (err) {
      setError(err.message);
    }
  }

  let content;
  if (!consentGiven) {
    content = <ConsentScreen onAccept={handleAccept} />;
  } else if (error) {
    content = <p className="status status-error" role="alert">Hata: {error}</p>;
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
      </header>
      <div className="card">{content}</div>
    </main>
  );
}

export default App;