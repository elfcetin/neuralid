import { useCallback, useEffect, useMemo, useState } from 'react';
import { LANGS, LanguageContext, detectLanguage, saveLanguage } from './language';

// Seçili dili tutar, <html lang> özniteliğini günceller
function LanguageProvider({ children, initial }) {
  const [lang, setLangState] = useState(() => initial ?? detectLanguage());
  const setLang = useCallback((next) => {
    if (!LANGS.includes(next)) return;
    saveLanguage(next);
    setLangState(next);
  }, []);
  useEffect(() => {
    document.documentElement.lang = lang;
  }, [lang]);
  const value = useMemo(() => ({ lang, setLang }), [lang, setLang]);
  return <LanguageContext.Provider value={value}>{children}</LanguageContext.Provider>;
}

export default LanguageProvider;
