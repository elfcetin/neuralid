import { useEffect, useRef, useState } from 'react';
import TestFrame from '../../ui/TestFrame';
import { createRecorder } from '../mouse/recorder';
import {
  COLORS, COLOR_ORDER, FEEDBACK_MS, FIXATION_MS, KEY_COLORS, PRACTICE, Phase, StroopEventType, TIMEOUT_MS, TRIALS,
  responseValue, stimulusValue,
} from './stroop';

/**
 * Stroop (STROOP). Bir renk adı (KIRMIZI, YEŞİL, MAVİ, SARI) aynı ya da başka renkte yazılır; katılımcı
 * yazının RENGİNE göre tuşa basar: D kırmızı, F yeşil, J mavi, K sarı (KeyboardEvent.code: klavye düzeninden
 * bağımsız). Önce 8 alıştırma (geri bildirimli), sonra 24 asıl deneme. Dizi herkes için aynı (stroop.js).
 *
 * Yalnızca asıl denemeler kaydedilir: alıştırmanın uyaranları, cevapları ve tuşları sunucuya gitmez.
 * Olayları kendisi kaydeder (fare testleri gibi; App onları segment kapanmadan /logs/sync ile gönderir):
 * uyaran ekrana çizildiği karede (requestAnimationFrame zamanı), tuşlar KeyboardEvent.timeStamp ile. Tepki
 * süresi sunucuda uyaran ile cevap arasından hesaplanır. Basılı tutulan tuşun tekrarları yok sayılır.
 */
function StroopTest({ index = 1, total = 1, busy, onComplete }) {
  const [recorder] = useState(() => createRecorder('STROOP'));
  const [done, setDone] = useState(false);

  const instructions = (
    <>
      <p>
        Ekranda bir renk adı göreceksiniz. Kelimeyi değil, <strong>yazının rengini</strong> söyleyen tuşa
        basın; olabildiğince <strong>hızlı ve doğru</strong>.
      </p>
      <KeyLegend />
      <ul>
        <li>Örnek: <span className="stroop-inline" style={{ color: COLORS.B.ink }}>KIRMIZI</span> mavi yazılmışsa J'ye basın.</li>
        <li>Önce kısa bir alıştırma var (doğru/yanlış gösterilir), sonra {TRIALS.length} deneme.</li>
        <li>Parmaklarınızı D, F, J ve K tuşlarının üstünde tutun.</li>
      </ul>
    </>
  );

  return (
    <TestFrame title="Stroop" instructions={instructions} index={index} total={total} busy={busy}
      canContinue={done} onContinue={() => onComplete(recorder.snapshot())}>
      <StroopBoard recorder={recorder} onDone={() => setDone(true)} />
    </TestFrame>
  );
}

function KeyLegend() {
  return (
    <ul className="stroop-legend" aria-label="Tuşlar">
      {COLOR_ORDER.map((c) => (
        <li key={c}>
          <kbd>{COLORS[c].label}</kbd>
          <span className="stroop-swatch" style={{ background: COLORS[c].ink }} aria-hidden="true" />
          {COLORS[c].name}
        </li>
      ))}
    </ul>
  );
}

// Aşamalar: practice → pause → test → done. Bir denemenin adımları: fixation → stimulus → (feedback) → iti
function StroopBoard({ recorder, onDone }) {
  const [phase, setPhase] = useState('practice');
  const [trialIndex, setTrialIndex] = useState(0);
  const [step, setStep] = useState('fixation');
  const [lastCorrect, setLastCorrect] = useState(null);
  const live = useRef({ shown: false, answered: false });

  const trials = phase === 'practice' ? PRACTICE : TRIALS;
  const phaseCode = phase === 'practice' ? Phase.PRACTICE : Phase.TEST;
  const trial = trials[trialIndex];
  const running = phase === 'practice' || phase === 'test';
  // Alıştırma kaydedilmez: yalnızca asıl denemelerin olayları sunucuya gider
  const recording = phase === 'test';

  // Adım zamanlayıcıları
  useEffect(() => {
    if (!running) return undefined;
    let timer;
    let frame;
    if (step === 'fixation') {
      live.current = { shown: false, answered: false };
      timer = setTimeout(() => setStep('stimulus'), FIXATION_MS);
    } else if (step === 'stimulus') {
      frame = requestAnimationFrame((t) => {
        if (recording) recorder.add(StroopEventType.STIMULUS, stimulusValue(phaseCode, trialIndex, trial), t);
        live.current.shown = true;
      });
      timer = setTimeout(() => {
        if (live.current.answered) return;
        live.current.answered = true;
        if (recording) recorder.add(StroopEventType.TIMEOUT, `${phaseCode}:${trialIndex}`);
        setLastCorrect(false);
        setStep(phase === 'practice' ? 'feedback' : 'iti');
      }, TIMEOUT_MS);
    } else if (step === 'feedback') {
      timer = setTimeout(() => setStep('iti'), FEEDBACK_MS);
    } else if (step === 'iti') {
      timer = setTimeout(() => {
        if (trialIndex + 1 < trials.length) {
          setTrialIndex(trialIndex + 1);
          setStep('fixation');
        } else if (phase === 'practice') {
          setPhase('pause');
        } else {
          setPhase('done');
          onDone();
        }
      }, trial.iti);
    }
    return () => {
      clearTimeout(timer);
      if (frame) cancelAnimationFrame(frame);
    };
    // onDone ve recorder değişmez; trial trialIndex'ten gelir
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [running, phase, trialIndex, step]);

  // Tuşlar: yalnızca D, F, J, K
  useEffect(() => {
    function handleDown(e) {
      const answer = KEY_COLORS[e.code];
      if (!answer) return;
      e.preventDefault();
      if (e.repeat) return;
      if (recording) recorder.add(StroopEventType.KEYDOWN, e.code, e.timeStamp);
      const s = live.current;
      if (!running || step !== 'stimulus' || !s.shown || s.answered) return;
      s.answered = true;
      if (recording) recorder.add(StroopEventType.RESPONSE, responseValue(phaseCode, trialIndex, trial, answer), e.timeStamp);
      setLastCorrect(answer === trial.ink);
      setStep(phase === 'practice' ? 'feedback' : 'iti');
    }
    function handleUp(e) {
      if (KEY_COLORS[e.code] && recording) recorder.add(StroopEventType.KEYUP, e.code, e.timeStamp);
    }
    window.addEventListener('keydown', handleDown);
    window.addEventListener('keyup', handleUp);
    return () => {
      window.removeEventListener('keydown', handleDown);
      window.removeEventListener('keyup', handleUp);
    };
  }, [recorder, running, recording, phase, phaseCode, trialIndex, trial, step]);

  function startTest() {
    setPhase('test');
    setTrialIndex(0);
    setStep('fixation');
    setLastCorrect(null);
  }

  if (phase === 'pause') {
    return (
      <div className="stroop-test">
        <p className="callout callout-info" role="status">
          Alıştırma bitti. Asıl denemelerde doğru/yanlış gösterilmez; aynı hızda ve dikkatle devam edin.
        </p>
        <KeyLegend />
        <div className="panel-actions">
          <button type="button" className="btn btn-primary" onClick={startTest}>Asıl denemelere başla</button>
        </div>
      </div>
    );
  }
  if (phase === 'done') {
    return <p className="callout callout-success" role="status">Tamamlandı. “Devam” ile geçebilirsiniz.</p>;
  }

  return (
    <div className="stroop-test">
      <p className="stroop-progress">
        {phase === 'practice' ? 'Alıştırma' : 'Deneme'} {trialIndex + 1}/{trials.length}
      </p>
      <div className="stroop-stage" data-testid="stroop-stage" data-step={step} aria-live="off">
        {step === 'fixation' && <span className="stroop-fixation" aria-hidden="true">+</span>}
        {step === 'stimulus' && (
          <span className="stroop-word" data-testid="stroop-word" data-ink={trial.ink}
            style={{ color: COLORS[trial.ink].ink }}>
            {COLORS[trial.word].word}
          </span>
        )}
        {step === 'feedback' && (
          <span className="stroop-feedback" data-correct={lastCorrect ? 'true' : 'false'}>
            {lastCorrect ? 'Doğru' : 'Yanlış'}
          </span>
        )}
      </div>
      <KeyLegend />
    </div>
  );
}

export default StroopTest;
