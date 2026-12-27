import { useState } from 'react';
import { useText } from '../../i18n/language';
import ProgressBar from '../../ui/ProgressBar';

// Her testin ortak çerçevesi: başlık, kısa talimat, ilerleme; önce "Başla", test bitince "Devam".
//
//   <TestFrame title="…" instructions={<p>…</p>} index={2} total={5} busy={busy}
//              onContinue={onComplete} canContinue={answered}>
//     {içerik}
//   </TestFrame>
//
// - Talimat aşamasında yalnızca talimat görünür; "Başla" ile içerik açılır (onStart varsa çağrılır).
// - Olayları çerçeve değil test yakalar: içerik kendi alanında useEventCapture kullanır. Çerçeve
//   aşama geçişinde gecikme ya da animasyon eklemez (ölçümü etkilemesin).
// - "Devam" testi bitirir (App'te onComplete): canContinue false ya da busy iken kapalı.
// - canStart false iken "Başla" kapalı (ör. fare testinde cihaz seçilmeden). className çerçeveye eklenir
//   (ör. fare testlerinin geniş alanı için).
const TEXT = {
  tr: { battery: 'Batarya', unit: 'test', start: 'Başla', continue: 'Devam' },
  en: { battery: 'Battery', unit: 'tests', start: 'Start', continue: 'Continue' },
};

function TestFrame({
  title, instructions, index, total, busy = false, canContinue = true, canStart = true,
  onStart, onContinue, continueLabel, className = '', children, extraStart,
}) {
  const t = useText(TEXT);
  const [started, setStarted] = useState(false);

  function handleStart() {
    setStarted(true);
    onStart?.();
  }

  // İsteğe bağlı ikinci başlangıç (ör. Stroop'ta "Önce alıştırma yap"): "Başla"nın yanında, ikincil düğme
  function handleExtraStart() {
    extraStart.onStart();
    handleStart();
  }

  return (
    <section className={`panel panel-wide test-frame ${className}`.trim()} aria-labelledby="test-frame-title"
      data-phase={started ? 'running' : 'intro'}>
      <header className="panel-head">
        <p className="eyebrow">Test {index}/{total}</p>
        <h2 id="test-frame-title">{title}</h2>
      </header>
      <ProgressBar value={index - 1} total={total} label={t.battery} unit={t.unit} />

      {started ? (
        <>
          <div className="test-frame-body">{children}</div>
          <div className="panel-actions">
            <button type="button" className="btn btn-primary btn-lg" onClick={onContinue}
              disabled={busy || !canContinue}>
              {continueLabel ?? t.continue}
            </button>
          </div>
        </>
      ) : (
        <>
          <div className="test-frame-instructions">{instructions}</div>
          <div className="panel-actions">
            <button type="button" className="btn btn-primary btn-lg" onClick={handleStart} disabled={busy || !canStart}>
              {t.start}
            </button>
            {extraStart && (
              <button type="button" className="btn btn-ghost btn-lg" onClick={handleExtraStart}
                disabled={busy || !canStart}>
                {extraStart.label}
              </button>
            )}
          </div>
        </>
      )}
    </section>
  );
}

export default TestFrame;
