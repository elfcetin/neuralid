import Logo from '../../brand/Logo';
import ThemeToggle from '../../brand/ThemeToggle';
import { useTheme } from '../../theme';
import { Mode } from '../flow';
import RiskGauge from './RiskGauge';

// Üst bar: logo; sağda DEMO rozeti, katılımcı, (demo) risk göstergesi, tema ve çıkış.
// Başlıktaki tıklamalar ölçülmez: olay yakalama yalnızca form ve test alanlarında.
function AppHeader({ mode, actorCode, signedIn, risk, onChangeParticipant, onLogout }) {
  const { theme, toggleTheme } = useTheme();
  const demo = mode === Mode.DEMO;
  return (
    <header className="app-header">
      <div className="app-header-inner">
        <div className="app-header-brand">
          <Logo as="h1" className="app-title" />
          {demo && <span className="badge badge-demo">Demo</span>}
        </div>
        {demo && <div className="app-header-gauge"><RiskGauge risk={risk} /></div>}
        <div className="app-header-tools">
          {actorCode && (
            <p className="participant-badge">
              <span className="participant-label">Katılımcı</span>
              <strong>{actorCode}</strong>
              {!signedIn && (
                <button type="button" className="btn-link" onClick={onChangeParticipant}>Değiştir</button>
              )}
            </p>
          )}
          <ThemeToggle theme={theme} onToggle={toggleTheme} />
          {signedIn && (
            <button type="button" className="btn btn-ghost btn-small" onClick={onLogout}>Çıkış yap</button>
          )}
        </div>
      </div>
    </header>
  );
}

export default AppHeader;
