import Logo from '../../brand/Logo';
import ThemeToggle from '../../brand/ThemeToggle';
import LanguageToggle from '../../i18n/LanguageToggle';
import { useText } from '../../i18n/language';
import { useTheme } from '../../theme';
import { Mode } from '../flow';
import RiskGauge from './RiskGauge';

// Üst bar: logo; sağda DEMO rozeti, katılımcı, (demo) risk göstergesi, tema ve çıkış.
// Başlıktaki tıklamalar ölçülmez: olay yakalama yalnızca form ve test alanlarında.
const TEXT = {
  tr: { participant: 'Katılımcı', change: 'Değiştir', logout: 'Çıkış yap' },
  en: { participant: 'Participant', change: 'Change', logout: 'Sign out' },
};

// Dil düğmesi oturum açıkken gizlenir: test sırasında arayüz değişmesin
function AppHeader({ mode, actorCode, signedIn, risk, onChangeParticipant, onLogout }) {
  const t = useText(TEXT);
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
              <span className="participant-label">{t.participant}</span>
              <strong>{actorCode}</strong>
              {!signedIn && (
                <button type="button" className="btn-link" onClick={onChangeParticipant}>{t.change}</button>
              )}
            </p>
          )}
          {!signedIn && <LanguageToggle />}
          <ThemeToggle theme={theme} onToggle={toggleTheme} />
          {signedIn && (
            <button type="button" className="btn btn-ghost btn-small" onClick={onLogout}>{t.logout}</button>
          )}
        </div>
      </div>
    </header>
  );
}

export default AppHeader;
