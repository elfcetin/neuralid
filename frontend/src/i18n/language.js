import { createContext, useContext } from 'react';

// Arayüz dili: Türkçe ve İngilizce. Sıra: ?lang=en|tr bağlantısı > kullanıcının seçimi (bu tarayıcıda
// hatırlanır) > tarayıcı dili (Türkçe ise tr, değilse en). Testlerin içerik dili (paragraf, Stroop) ayrıdır:
// hesaba bağlıdır ve sunucudan gelir (segment.language).
export const LANGS = Object.freeze(['tr', 'en']);
const STORAGE_KEY = 'neuralid-lang';

function readStored() {
  try {
    return globalThis.localStorage?.getItem(STORAGE_KEY) ?? null;
  } catch {
    return null;
  }
}

export function detectLanguage({
  search = globalThis.location?.search ?? '',
  stored = readStored(),
  languages = globalThis.navigator?.languages ?? [globalThis.navigator?.language].filter(Boolean),
} = {}) {
  const fromLink = new URLSearchParams(search).get('lang');
  if (LANGS.includes(fromLink)) return fromLink;
  if (LANGS.includes(stored)) return stored;
  if (languages.length === 0) return 'tr';
  return languages.some((l) => String(l).toLowerCase().startsWith('tr')) ? 'tr' : 'en';
}

export function saveLanguage(lang) {
  try {
    globalThis.localStorage?.setItem(STORAGE_KEY, lang);
  } catch {
    // depolama yoksa yalnızca bu sayfada geçerli
  }
}

export const LanguageContext = createContext(null);

// Sağlayıcı yoksa (tek başına çizilen bileşen, test) algılanan dil, değiştirilemez
export function useLang() {
  return useContext(LanguageContext) ?? { lang: detectLanguage(), setLang: () => {} };
}

// Bileşenin kendi metinleri: { tr: {...}, en: {...} } → seçili dilinki
export function useText(texts) {
  return texts[useLang().lang] ?? texts.tr;
}
