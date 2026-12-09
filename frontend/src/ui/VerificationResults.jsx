import {
  averageScoreLabel,
  overallVerdict,
  scoreLabel,
  statusLabel,
  statusTone,
} from '../services/verificationResult';
import { taskTypeLabel } from '../services/taskTypes';

// Demo modu bitiş ekranı. rows: [{ sessionId, order, taskType, entry }], görev sırasıyla.
function VerificationResults({ participantCode, rows }) {
  return (
    <section className="verification">
      <h2>Katılımcı {participantCode} — doğrulama sonucu</h2>
      <table className="verification-table">
        <thead>
          <tr>
            <th scope="col">Görev</th>
            <th scope="col">Durum</th>
            <th scope="col">Skor</th>
          </tr>
        </thead>
        <tbody>
          {rows.map(({ sessionId, order, taskType, entry }) => (
            <tr key={sessionId}>
              <td>{order}. {taskTypeLabel(taskType)}</td>
              <td>
                <span className={`verification-status verification-status-${statusTone(entry)}`}>
                  {statusLabel(entry)}
                </span>
              </td>
              <td className="verification-score">{scoreLabel(entry)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p className="verification-average" aria-live="polite">
        {averageScoreLabel(rows.map((r) => r.entry))}
      </p>
      <p className="verification-verdict" role="status" aria-live="polite">
        {overallVerdict(rows.map((r) => r.entry))}
      </p>
    </section>
  );
}

export default VerificationResults;
