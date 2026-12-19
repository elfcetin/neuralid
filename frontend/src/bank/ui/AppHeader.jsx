import { Mode } from '../flow';
import RiskGauge from './RiskGauge';

// Üst bar: başlık, katılımcı, çıkış ve (demo modunda) risk göstergesi. Görsel tasarım sonraki adımda.
function AppHeader({ mode, actorCode, signedIn, risk, onChangeParticipant, onLogout }) {
  return (
    <header className="bank-header">
      <div className="bank-header-inner">
        <h1 className="app-title">NeuralID</h1>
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
          {mode === Mode.DEMO && <RiskGauge risk={risk} />}
        </div>
      </div>
    </header>
  );
}

export default AppHeader;
