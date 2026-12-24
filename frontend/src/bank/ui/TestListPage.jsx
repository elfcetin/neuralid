import { useLang, useText } from '../../i18n/language';
import ProgressBar from '../../ui/ProgressBar';
import { CheckIcon } from '../../ui/icons';
import { segmentLabel } from '../flow';

// Adımın durumu: data-state (CSS) dilden bağımsız, görünen ad dile göre
const State = Object.freeze({ DONE: 'done', NEXT: 'next', WAITING: 'waiting' });

const TEXT = {
  tr: {
    eyebrow: 'Adım 3 · Testler', title: 'Testler',
    lead: 'Testleri sırayla tamamlayın. Doğru ya da yanlış cevap yok; her zamanki gibi davranmanız yeterli.',
    emptyTitle: 'Bu oturumda test yok.', emptyText: 'Giriş adımı tamamlandı. Oturumu bitirebilirsiniz.',
    progress: 'İlerleme', unit: 'test', start: 'Teste başla', finish: 'Bitir',
    states: { done: 'Tamamlandı', next: 'Sırada', waiting: 'Bekliyor' },
  },
  en: {
    eyebrow: 'Step 3 · Tests', title: 'Tests',
    lead: 'Complete the tests in order. There are no right or wrong answers; just behave as you normally would.',
    emptyTitle: 'There are no tests in this session.', emptyText: 'Sign-in is complete. You can finish the session.',
    progress: 'Progress', unit: 'tests', start: 'Start test', finish: 'Finish',
    states: { done: 'Done', next: 'Next', waiting: 'Waiting' },
  },
};

// Oturumun testleri ve ilerleme. Sıradaki test varsa başlatılır, yoksa oturum bitirilir.
function TestListPage({ tests, completedCount, next, busy, onStart, onFinish }) {
  const t = useText(TEXT);
  const { lang } = useLang();
  const empty = tests.length === 0;
  return (
    <section className="panel panel-wide" aria-labelledby="tests-title">
      <header className="panel-head">
        <p className="eyebrow">{t.eyebrow}</p>
        <h2 id="tests-title">{t.title}</h2>
        {!empty && <p className="panel-lead">{t.lead}</p>}
      </header>

      {empty ? (
        <div className="empty-state">
          <EmptyIllustration />
          <p className="empty-state-title">{t.emptyTitle}</p>
          <p className="empty-state-text">{t.emptyText}</p>
        </div>
      ) : (
        <>
          <ProgressBar value={completedCount} total={tests.length} label={t.progress} unit={t.unit} />
          <ol className="test-list">
            {tests.map((test, i) => {
              const state = i < completedCount ? State.DONE : (test === next ? State.NEXT : State.WAITING);
              return (
                <li key={test} className="test-step" data-state={state}
                  aria-current={state === State.NEXT ? 'step' : undefined}>
                  <span className="test-step-index" aria-hidden="true">
                    {state === State.DONE ? <CheckIcon size={16} strokeWidth={2.4} /> : i + 1}
                  </span>
                  <span className="test-step-name">{segmentLabel(test, lang)}</span>
                  <span className="test-step-state">{t.states[state]}</span>
                </li>
              );
            })}
          </ol>
        </>
      )}

      <div className="panel-actions">
        {next
          ? <button type="button" className="btn btn-primary btn-lg" onClick={onStart} disabled={busy}>{t.start}</button>
          : <button type="button" className="btn btn-primary btn-lg" onClick={onFinish} disabled={busy}>{t.finish}</button>}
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
