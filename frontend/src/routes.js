// Adres → sayfa. "/" tanıtım sitesi, "/test" katılımcı uygulaması (?demo=1 orada okunur), "/admin"
// analist paneli, "/onizleme" ekran önizlemesi (yalnızca geliştirme sunucusu).
// Eski bağlantılar: "/?demo=…" uygulama adresiydi; aynı sorguyla "/test"e yönlenir.
export const Page = Object.freeze({ SITE: 'site', TEST: 'test', ADMIN: 'admin', PREVIEW: 'preview' });

export function resolveRoute(pathname, search = '', { dev = false } = {}) {
  const path = pathname.replace(/\/+$/, '');
  if (path === '') {
    return new URLSearchParams(search).has('demo') ? { redirect: `/test${search}` } : { page: Page.SITE };
  }
  if (path === '/test') return { page: Page.TEST };
  if (path === '/admin') return { page: Page.ADMIN };
  if (dev && path === '/onizleme') return { page: Page.PREVIEW };
  return { page: Page.SITE };
}
