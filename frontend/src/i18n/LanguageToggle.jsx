import { useLang } from './language';

// TR/EN düğmesi: diğer dilin kısaltmasını gösterir, basınca o dile geçer (seçim hatırlanır)
function LanguageToggle({ className = '' }) {
  const { lang, setLang } = useLang();
  const next = lang === 'tr' ? 'en' : 'tr';
  const label = lang === 'tr' ? 'Switch to English' : 'Türkçeye geç';
  return (
    <button type="button" className={`lang-toggle ${className}`.trim()} onClick={() => setLang(next)}
      aria-label={label} title={label} lang={next}>
      {next.toUpperCase()}
    </button>
  );
}

export default LanguageToggle;
