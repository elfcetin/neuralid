import { useEffect, useRef, useState } from 'react';

// Kapsayıcının genişliği (px). Grafikler bu genişlikte, ölçeklenmeden çizilir: dar ekranda yazılar
// küçülmesin. ResizeObserver yoksa (eski tarayıcı, jsdom) varsayılan genişlik.
export function useWidth(fallback = 560, min = 260) {
  const ref = useRef(null);
  const [width, setWidth] = useState(fallback);
  useEffect(() => {
    const el = ref.current;
    if (!el || typeof ResizeObserver === 'undefined') return undefined;
    const observer = new ResizeObserver(([entry]) => {
      setWidth(Math.max(min, Math.floor(entry.contentRect.width)));
    });
    observer.observe(el);
    return () => observer.disconnect();
  }, [min]);
  return [ref, width];
}

// Türkçede yüzde işareti önde (%40), İngilizcede sonda (40%)
export const formatPercent = (value, lang = 'tr') => (lang === 'en' ? `${Math.round(value)}%` : `%${Math.round(value)}`);
