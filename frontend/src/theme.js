// Açık/koyu tema. Seçim <html data-theme> ile uygulanır (renkler styles/tokens.css'te).
// Kullanıcı seçmediyse sistem ayarı (prefers-color-scheme) geçerlidir ve sistem değişince izlenir;
// seçerse localStorage'da saklanır. localStorage gizli modda ya da kapalıyken hata atabilir: yok sayılır.
// index.html'deki küçük betik aynı kuralı ilk boyamadan önce uygular (açılışta beyaz parlama olmasın).
import { useEffect, useState } from 'react';

export const Theme = Object.freeze({ LIGHT: 'light', DARK: 'dark' });
export const THEME_STORAGE_KEY = 'neuralid-theme';
const DARK_QUERY = '(prefers-color-scheme: dark)';

export function storedTheme() {
  try {
    const value = window.localStorage.getItem(THEME_STORAGE_KEY);
    return value === Theme.LIGHT || value === Theme.DARK ? value : null;
  } catch {
    return null;
  }
}

export function saveTheme(theme) {
  try {
    window.localStorage.setItem(THEME_STORAGE_KEY, theme);
  } catch {
    // Saklanamazsa seçim yalnızca bu sayfa açıkken geçerli
  }
}

function darkQuery() {
  return typeof window.matchMedia === 'function' ? window.matchMedia(DARK_QUERY) : null;
}

export function systemTheme() {
  return darkQuery()?.matches ? Theme.DARK : Theme.LIGHT;
}

export function initialTheme() {
  return storedTheme() ?? systemTheme();
}

export function applyTheme(theme) {
  document.documentElement.dataset.theme = theme;
}

// Etkin tema ve değiştirici. Değiştirilen tema saklanır; o andan sonra sistem ayarı izlenmez.
export function useTheme() {
  const [theme, setTheme] = useState(initialTheme);

  useEffect(() => {
    applyTheme(theme);
  }, [theme]);

  useEffect(() => {
    const query = darkQuery();
    if (!query || storedTheme()) return undefined;
    const follow = (e) => {
      if (!storedTheme()) setTheme(e.matches ? Theme.DARK : Theme.LIGHT);
    };
    query.addEventListener('change', follow);
    return () => query.removeEventListener('change', follow);
  }, []);

  function toggleTheme() {
    const next = theme === Theme.DARK ? Theme.LIGHT : Theme.DARK;
    saveTheme(next);
    setTheme(next);
  }

  return { theme, toggleTheme };
}
