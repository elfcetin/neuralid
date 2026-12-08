import { useEffect, useRef, useState } from 'react';
import { InteractionSubject } from './InteractionSubject';
import { Logger } from '../logging/Logger';
import { EventType } from '../logging/EventType';
import { createEvent } from '../logging/InteractionEvent';
import { submitAnswer } from '../services/userSessionService';
import { ApiError } from '../services/apiClient';
import { taskTypeLabel } from '../services/taskTypes';
import PuzzleView from './PuzzleView';
import TypingView from './TypingView';
import MouseView from './MouseView';

// Fare testinin cevabı: görev cevap kutusu olmadan, slider tamamlanınca gönderilir
const MOUSE_ANSWER = 'DONE';

function TaskView({ task, sessionId, current, total, onSubmitted }) {
  const [answer, setAnswer] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState(null);
  const submittingRef = useRef(false);
  const lastMoveRef = useRef(0); // son kaydedilen MOUSE_MOVE zamanı (performance.now)
  const subjectRef = useRef(new InteractionSubject());

  const isMouse = task.taskType === 'MOUSE';
  const isTyping = task.taskType === 'TYPING';

  useEffect(() => {
    const logger = Logger.getInstance();
    const subject = subjectRef.current;
    subject.subscribe(logger);
    logger.startSession(sessionId);
    return () => {
      logger.endSession();
      subject.unsubscribe(logger);
    };
  }, [sessionId]);

  function notify(event) {
    subjectRef.current.notify(event);
  }

  // KEYSTROKE / KEY_UP değeri ham tuş (KeyboardEvent.key); kategoriye backend çevirir
  function handleKeyDown(e) {
    if (e.repeat) return; // basılı tutunca tekrar eden keydown'ları loglama
    const isDeletion = e.key === 'Backspace' || e.key === 'Delete';
    notify(createEvent(isDeletion ? EventType.DELETION : EventType.KEYSTROKE, isDeletion ? null : e.key));
  }

  function handleKeyUp(e) {
    notify(createEvent(EventType.KEY_UP, e.key));
  }

  function handleMouseMove(e) {
    const now = performance.now();
    if (now - lastMoveRef.current < 100) return; // en fazla 100 ms'de bir
    lastMoveRef.current = now;
    // Görev kartına göre koordinat: ekran boyutu/kaydırmadan bağımsız
    const rect = e.currentTarget.getBoundingClientRect();
    const x = Math.round(e.clientX - rect.left);
    const y = Math.round(e.clientY - rect.top);
    notify(createEvent(EventType.MOUSE_MOVE, `${x},${y}`));
  }

  function handleClick(e) {
    notify(createEvent(EventType.MOUSE_CLICK, e.target.id || e.target.tagName));
  }

  async function submit(value) {
    // Ref ile kilit: state güncellenmeden gelen ikinci tıklama/Enter'ı da engeller
    if (!value || submittingRef.current) return;

    submittingRef.current = true;
    setSubmitting(true);
    setSubmitError(null);
    try {
      await Logger.getInstance().endSession();
      await submitAnswer(sessionId, value);
      onSubmitted?.();
    } catch (err) {
      // 409: oturum zaten SUBMITTED (ör. zaman aşımına uğrayan ilk istek sunucuda kaydedilmiş)
      if (err instanceof ApiError && err.status === 409) {
        onSubmitted?.();
        return;
      }
      setSubmitError('Cevabınız gönderilemedi. Lütfen tekrar deneyin.');
      submittingRef.current = false;
      setSubmitting(false);
    }
  }

  function handleSubmit(e) {
    e.preventDefault();
    submit(answer.trim());
  }

  let body;
  if (task.taskType === 'PUZZLE') {
    body = <PuzzleView content={task.content} />;
  } else if (isTyping) {
    body = <TypingView text={task.content} />;
  } else {
    body = <h2 className="task-content">{task.content}</h2>;
  }

  return (
    // Fare testi kendi koordinat sistemiyle (alan / ray yüzdesi) kaydeder; kart seviyesinde loglanmaz
    <section
      className="task"
      onClick={isMouse ? undefined : handleClick}
      onMouseMove={isMouse ? undefined : handleMouseMove}
    >
      <div className="task-meta">
        {current != null && total != null && (
          <span className="task-progress">Görev {current} / {total}</span>
        )}
        <span>Görev tipi: {taskTypeLabel(task.taskType)} · Zorluk: {task.difficulty}</span>
      </div>
      {isMouse ? (
        <MouseView
          content={task.content}
          notify={notify}
          onComplete={() => submit(MOUSE_ANSWER)}
          submitting={submitting}
          submitError={submitError}
        />
      ) : (
        <>
          {body}
          <form onSubmit={handleSubmit} noValidate>
            <label className="visually-hidden" htmlFor="answer">Cevabınız</label>
            <input
              id="answer"
              className="answer-input"
              type="text"
              value={answer}
              onChange={(e) => setAnswer(e.target.value)}
              // Klavye testinde yapıştırma yok: tuş dinamiği ölçülüyor
              onPaste={isTyping ? (e) => e.preventDefault() : undefined}
              onDrop={isTyping ? (e) => e.preventDefault() : undefined}
              placeholder={isTyping ? 'Metni buraya yazın' : 'Cevabınız'}
              autoFocus
              autoComplete="off"
              autoCorrect="off"
              autoCapitalize="off"
              spellCheck={false}
              onKeyDown={handleKeyDown}
              onKeyUp={handleKeyUp}
              aria-invalid={submitError ? true : undefined}
              aria-describedby={submitError ? 'submit-error' : undefined}
            />
            {submitError && (
              <p id="submit-error" className="status status-error form-error" role="alert">{submitError}</p>
            )}
            <button id="submit" type="submit" className="btn-primary" disabled={!answer.trim() || submitting}>
              {submitting ? 'Gönderiliyor...' : 'Gönder'}
            </button>
          </form>
        </>
      )}
    </section>
  );
}

export default TaskView;
