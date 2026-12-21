import { useState } from 'react';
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
function TestFrame({
  title, instructions, index, total, busy = false, canContinue = true, canStart = true,
  onStart, onContinue, continueLabel = 'Devam', className = '', children,
}) {
  const [started, setStarted] = useState(false);

  function handleStart() {
    setStarted(true);
    onStart?.();
  }

  return (
    <section className={`panel panel-wide test-frame ${className}`.trim()} aria-labelledby="test-frame-title"
      data-phase={started ? 'running' : 'intro'}>
      <header className="panel-head">
        <p className="eyebrow">Test {index}/{total}</p>
        <h2 id="test-frame-title">{title}</h2>
      </header>
      <ProgressBar value={index - 1} total={total} label="Batarya" unit="test" />

      {started ? (
        <>
          <div className="test-frame-body">{children}</div>
          <div className="panel-actions">
            <button type="button" className="btn btn-primary btn-lg" onClick={onContinue}
              disabled={busy || !canContinue}>
              {continueLabel}
            </button>
          </div>
        </>
      ) : (
        <>
          <div className="test-frame-instructions">{instructions}</div>
          <div className="panel-actions">
            <button type="button" className="btn btn-primary btn-lg" onClick={handleStart} disabled={busy || !canStart}>
              Başla
            </button>
          </div>
        </>
      )}
    </section>
  );
}

export default TestFrame;
