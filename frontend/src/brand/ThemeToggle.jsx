import { Theme } from '../theme';
import { useText } from '../i18n/language';

const TEXT = {
  tr: { light: 'Açık temaya geç', dark: 'Koyu temaya geç' },
  en: { light: 'Switch to light theme', dark: 'Switch to dark theme' },
};

const Sun = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" aria-hidden="true" focusable="false" fill="none"
    stroke="currentColor" strokeWidth="1.8" strokeLinecap="round">
    <circle cx="12" cy="12" r="4" />
    <path d="M12 2.5v2M12 19.5v2M4.6 4.6l1.4 1.4M18 18l1.4 1.4M2.5 12h2M19.5 12h2M4.6 19.4 6 18M18 6l1.4-1.4" />
  </svg>
);

const Moon = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" aria-hidden="true" focusable="false" fill="none"
    stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
    <path d="M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5Z" />
  </svg>
);

// Başlıktaki tema düğmesi: açık temada ay (koyuya geç), koyu temada güneş (açığa geç)
function ThemeToggle({ theme, onToggle }) {
  const dark = theme === Theme.DARK;
  const t = useText(TEXT);
  const label = dark ? t.light : t.dark;
  return (
    <button type="button" className="theme-toggle" onClick={onToggle} aria-label={label} title={label}>
      {dark ? <Sun /> : <Moon />}
    </button>
  );
}

export default ThemeToggle;
