import ProgressBar from '../../ui/ProgressBar';
import { CheckIcon } from '../../ui/icons';
import { segmentLabel } from '../flow';

const STATE = Object.freeze({ DONE: 'Tamamlandı', NEXT: 'Sırada', WAITING: 'Bekliyor' });

// Oturumun testleri ve ilerleme. Sıradaki test varsa başlatılır, yoksa oturum bitirilir.
function TestListPage({ tests, completedCount, next, busy, onStart, onFinish }) {
  const empty = tests.length === 0;
  return (
    <section className="panel panel-wide" aria-labelledby="tests-title">
      <header className="panel-head">
        <p className="eyebrow">Adım 3 · Testler</p>
        <h2 id="tests-title">Testler</h2>
        {!empty && (
          <p className="panel-lead">
            Testleri sırayla tamamlayın. Doğru ya da yanlış cevap yok; her zamanki gibi davranmanız yeterli.
          </p>
        )}
      </header>

      {empty ? (
        <div className="empty-state">
          <EmptyIllustration />
          <p className="empty-state-title">Bu oturumda test yok.</p>
          <p className="empty-state-text">Giriş adımı tamamlandı. Oturumu bitirebilirsiniz.</p>
        </div>
      ) : (
        <>
          <ProgressBar value={completedCount} total={tests.length} label="İlerleme" unit="test" />
          <ol className="test-list">
            {tests.map((test, i) => {
              const state = i < completedCount ? STATE.DONE : (test === next ? STATE.NEXT : STATE.WAITING);
              return (
                <li key={test} className="test-step" data-state={state}
                  aria-current={state === STATE.NEXT ? 'step' : undefined}>
                  <span className="test-step-index" aria-hidden="true">
                    {state === STATE.DONE ? <CheckIcon size={16} strokeWidth={2.4} /> : i + 1}
                  </span>
                  <span className="test-step-name">{segmentLabel(test)}</span>
                  <span className="test-step-state">{state}</span>
                </li>
              );
            })}
          </ol>
        </>
      )}

      <div className="panel-actions">
        {next
          ? <button type="button" className="btn btn-primary btn-lg" onClick={onStart} disabled={busy}>Teste başla</button>
          : <button type="button" className="btn btn-primary btn-lg" onClick={onFinish} disabled={busy}>Bitir</button>}
      </div>
    </section>
  );
}

// Boş liste için sade bir çizim: tamamlanmış tek bir adım
function EmptyIllustration() {
  return (
    <svg className="empty-state-art" width="96" height="72" viewBox="0 0 96 72" aria-hidden="true" focusable="false">
      <rect x="8" y="10" width="80" height="52" rx="12" className="art-surface" />
      <rect x="22" y="26" width="34" height="6" rx="3" className="art-line" />
      <rect x="22" y="38" width="24" height="6" rx="3" className="art-line art-line-soft" />
      <circle cx="68" cy="35" r="10" className="art-accent" />
      <path d="m63.5 35.2 3.2 3.2 6-6.4" fill="none" className="art-check" strokeWidth="2.4"
        strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  );
}

export default TestListPage;
