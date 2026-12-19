import { segmentLabel } from '../flow';

// Oturumun testleri ve ilerleme. Sıradaki test varsa başlatılır, yoksa oturum bitirilir.
function TestListPage({ tests, completedCount, next, busy, onStart, onFinish }) {
  return (
    <section className="bank-panel" aria-labelledby="tests-title">
      <h2 id="tests-title">Testler</h2>
      {tests.length === 0
        ? <p className="panel-lead">Bu oturumda test yok.</p>
        : (
          <ol className="test-list">
            {tests.map((test, i) => {
              const state = i < completedCount ? 'Tamamlandı' : (test === next ? 'Sırada' : 'Bekliyor');
              return <li key={test} data-state={state}>{segmentLabel(test)} · {state}</li>;
            })}
          </ol>
        )}
      {next
        ? <button type="button" className="btn-primary" onClick={onStart} disabled={busy}>Teste başla</button>
        : <button type="button" className="btn-primary" onClick={onFinish} disabled={busy}>Bitir</button>}
    </section>
  );
}

export default TestListPage;
