import { Mode } from '../flow';
import RiskGauge from './RiskGauge';

// Üst bar: kurgusal marka, katılımcı, çıkış ve (demo modunda) sağ üstte risk göstergesi
function BankHeader({ mode, actorCode, signedIn, risk, action, onChangeParticipant, onLogout }) {
  return (
    <header className="bank-header">
      <div className="bank-header-inner">
        <div className="brand">
          <span className="brand-mark" aria-hidden="true">N</span>
          <span>
            <span className="brand-name">NeuralBank</span>
            <span className="brand-tagline">Kurgusal banka · araştırma prototipi</span>
          </span>
        </div>
        <div className="bank-header-side">
          {mode === Mode.DEMO && <span className="demo-pill">DEMO</span>}
          {actorCode && !signedIn && (
            <p className="participant-badge">
              Katılımcı: <strong>{actorCode}</strong>
              <span aria-hidden="true"> · </span>
              <button type="button" className="btn-link" onClick={onChangeParticipant}>Değiştir</button>
            </p>
          )}
          {signedIn && (
            <button type="button" className="btn-secondary btn-small" onClick={onLogout}>Çıkış yap</button>
          )}
          {mode === Mode.DEMO && <RiskGauge risk={risk} action={action} />}
        </div>
      </div>
    </header>
  );
}

export default BankHeader;
