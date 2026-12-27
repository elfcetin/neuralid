import { useEffect, useRef, useState } from 'react';
import { useLang, useText } from '../../../i18n/language';
import TestFrame from '../../ui/TestFrame';
import { createRecorder } from '../mouse/recorder';
import {
  COLORS, COLOR_ORDER, FEEDBACK_MS, FIXATION_MS, KEY_COLORS, PRACTICE, Phase, StroopEventType, TIMEOUT_MS, TRIALS,
  colorName, responseValue, stimulusValue, stroopWord,
} from './stroop';

const TEXT = {
  tr: {
    intro: <>Ekranda bir renk adı göreceksiniz. Kelimeyi değil, <strong>yazının rengini</strong> söyleyen tuşa basın; olabildiğince <strong>hızlı ve doğru</strong>.</>,
    example: (word) => <>Örnek: {word} mavi yazılmışsa J'ye basın.</>,
    practice: (n, m) => `Önce kısa bir alıştırma var (doğru/yanlış gösterilir; ${m}. denemeden sonra geçebilirsiniz), sonra ${n} deneme.`,
    noPractice: (n) => `Bu testi daha önce yaptınız: “Başla” ile doğrudan ${n} denemeye geçilir. İsterseniz önce alıştırma yapabilirsiniz.`,
    practiceButton: 'Önce alıştırma yap',
    skipPractice: 'Alıştırmayı geç',
    skipHint: (m) => `${m}. denemeden sonra geçebilirsiniz.`,
    fingers: 'Parmaklarınızı D, F, J ve K tuşlarının üstünde tutun.',
    keys: 'Tuşlar',
    pause: 'Alıştırma bitti. Asıl denemelerde doğru/yanlış gösterilmez; aynı hızda ve dikkatle devam edin.',
    startTest: 'Asıl denemelere başla',
    done: 'Tamamlandı. “Devam” ile geçebilirsiniz.',
    practiceLabel: 'Alıştırma', trialLabel: 'Deneme', correct: 'Doğru', wrong: 'Yanlış',
  },
  en: {
    intro: <>You will see the name of a colour. Press the key for the <strong>colour of the text</strong>, not the word; as <strong>quickly and accurately</strong> as you can.</>,
    example: (word) => <>Example: if {word} is written in blue, press J.</>,
    practice: (n, m) => `First there is a short practice (right/wrong is shown; you can skip it after trial ${m}), then ${n} trials.`,
    noPractice: (n) => `You have done this test before: “Start” takes you straight to the ${n} trials. You can practise first if you like.`,
    practiceButton: 'Practise first',
    skipPractice: 'Skip practice',
    skipHint: (m) => `You can skip after trial ${m}.`,
    fingers: 'Keep your fingers on the D, F, J and K keys.',
    keys: 'Keys',
    pause: 'Practice is over. In the real trials right/wrong is not shown; carry on at the same speed and with care.',
    startTest: 'Start the real trials',
    done: 'Done. You can move on with “Continue”.',
    practiceLabel: 'Practice', trialLabel: 'Trial', correct: 'Correct', wrong: 'Wrong',
  },
};

/**
 * Stroop (STROOP). Bir renk adı (KIRMIZI, YEŞİL, MAVİ, SARI) aynı ya da başka renkte yazılır; katılımcı
 * yazının RENGİNE göre tuşa basar: D kırmızı, F yeşil, J mavi, K sarı (KeyboardEvent.code: klavye düzeninden
 * bağımsız). Önce 8 alıştırma (geri bildirimli), sonra 24 asıl deneme. Dizi herkes için aynı (stroop.js).
 *
 * Alıştırma: ilk seferde kendiliğinden başlar. Kişi testi daha önce bitirdiyse (segment cevabındaki seenBefore)
 * "Başla" doğrudan asıl denemelere geçer; alıştırma isteyen için yanında "Önce alıştırma yap" düğmesi durur
 * (soru sorulmaz). Alıştırma sırasında "Alıştırmayı geç" {@link SKIP_PRACTICE_AFTER}. denemeden sonra açılır.
 *
 * Yalnızca asıl denemeler kaydedilir: alıştırmanın uyaranları, cevapları ve tuşları sunucuya gitmez.
 * Olayları kendisi kaydeder (fare testleri gibi; App onları segment kapanmadan /logs/sync ile gönderir):
 * uyaran ekrana çizildiği karede (requestAnimationFrame zamanı), tuşlar KeyboardEvent.timeStamp ile. Tepki
 * süresi sunucuda uyaran ile cevap arasından hesaplanır. Basılı tutulan tuşun tekrarları yok sayılır.
 */
// language: içeriğin dili (kelimeler); arayüz dili talimat ve tuş açıklamasında
// Alıştırma en az bu kadar deneme sürer; sonra "Alıştırmayı geç" açılır
export const SKIP_PRACTICE_AFTER = 5;

function StroopTest({ language, seenBefore = false, index = 1, total = 1, busy, onComplete }) {
  const t = useText(TEXT);
  const words = language === 'en' ? 'en' : 'tr';
  const [recorder] = useState(() => createRecorder('STROOP'));
  const [done, setDone] = useState(false);
  const [wantPractice, setWantPractice] = useState(false);
  const practice = !seenBefore || wantPractice;
  const extraStart = seenBefore ? { label: t.practiceButton, onStart: () => setWantPractice(true) } : undefined;

  const instructions = (
    <>
      <p>{t.intro}</p>
      <KeyLegend label={t.keys} />
      <ul>
        <li>{t.example(<span className="stroop-inline" style={{ color: COLORS.B.ink }}>{stroopWord('R', words)}</span>)}</li>
        <li>{seenBefore ? t.noPractice(TRIALS.length) : t.practice(TRIALS.length, SKIP_PRACTICE_AFTER)}</li>
        <li>{t.fingers}</li>
      </ul>
    </>
  );

  return (
    <TestFrame title="Stroop" instructions={instructions} index={index} total={total} busy={busy}
      canContinue={done} onContinue={() => onComplete(recorder.snapshot())} extraStart={extraStart}>
      <StroopBoard recorder={recorder} practice={practice} onDone={() => setDone(true)} t={t} words={words} />
    </TestFrame>
  );
}

function KeyLegend({ label }) {
  const { lang } = useLang();
  return (
    <ul className="stroop-legend" aria-label={label}>
      {COLOR_ORDER.map((c) => (
        <li key={c}>
          <kbd>{COLORS[c].label}</kbd>
          <span className="stroop-swatch" style={{ background: COLORS[c].ink }} aria-hidden="true" />
          {colorName(c, lang)}
        </li>
      ))}
    </ul>
  );
}

// Aşamalar: practice → pause → test → done. Bir denemenin adımları: fixation → stimulus → (feedback) → iti
function StroopBoard({ recorder, practice = true, onDone, t, words }) {
  // Board "Başla"dan sonra kurulur: alıştırma seçimi o anki haliyle başlangıç aşamasını belirler
  const [phase, setPhase] = useState(practice ? 'practice' : 'test');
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
        <p className="callout callout-info" role="status">{t.pause}</p>
        <KeyLegend label={t.keys} />
        <div className="panel-actions">
          <button type="button" className="btn btn-primary" onClick={startTest}>{t.startTest}</button>
        </div>
      </div>
    );
  }
  if (phase === 'done') {
    return <p className="callout callout-success" role="status">{t.done}</p>;
  }

  return (
    <div className="stroop-test">
      <p className="stroop-progress">
        {phase === 'practice' ? t.practiceLabel : t.trialLabel} {trialIndex + 1}/{trials.length}
      </p>
      <div className="stroop-stage" data-testid="stroop-stage" data-step={step} aria-live="off">
        {step === 'fixation' && <span className="stroop-fixation" aria-hidden="true">+</span>}
        {step === 'stimulus' && (
          <span className="stroop-word" data-testid="stroop-word" data-ink={trial.ink}
            style={{ color: COLORS[trial.ink].ink }}>
            {stroopWord(trial.word, words)}
          </span>
        )}
        {step === 'feedback' && (
          <span className="stroop-feedback" data-correct={lastCorrect ? 'true' : 'false'}>
            {lastCorrect ? t.correct : t.wrong}
          </span>
        )}
      </div>
      <KeyLegend />
      {phase === 'practice' && (
        <div className="panel-actions stroop-skip">
          {/* Fareyle basılır; odak düğmede kalmasın diye tuşlar (D F J K) yine pencereden dinlenir */}
          <button type="button" className="btn btn-ghost btn-small" onClick={() => setPhase('pause')}
            disabled={trialIndex < SKIP_PRACTICE_AFTER}
            aria-describedby={trialIndex < SKIP_PRACTICE_AFTER ? 'stroop-skip-hint' : undefined}>
            {t.skipPractice}
          </button>
          {trialIndex < SKIP_PRACTICE_AFTER && (
            <span id="stroop-skip-hint" className="field-hint">{t.skipHint(SKIP_PRACTICE_AFTER)}</span>
          )}
        </div>
      )}
    </div>
  );
}

export default StroopTest;
