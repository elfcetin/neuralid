import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './styles/tokens.css'
import './index.css'
import './styles/components.css'
import App from './App.jsx'
import AdminApp from './admin/AdminApp.jsx'
import SiteApp from './site/SiteApp.jsx'
import NotFoundPage from './site/NotFoundPage.jsx'
import { Page, resolveRoute } from './routes.js'
import LanguageProvider from './i18n/LanguageProvider.jsx'

// Sayfalar: routes.js. Önizleme yalnızca geliştirme sunucusunda yüklenir (üretim derlemesine girmez).
const route = resolveRoute(window.location.pathname, window.location.search, { dev: import.meta.env.DEV })

if (route.redirect) {
  window.location.replace(route.redirect)
} else {
  const root = createRoot(document.getElementById('root'))
  const render = (element) => root.render(<StrictMode><LanguageProvider>{element}</LanguageProvider></StrictMode>)
  if (import.meta.env.DEV && route.page === Page.PREVIEW) {
    import('./preview/PreviewApp.jsx').then(({ default: PreviewApp }) => render(<PreviewApp />))
  } else {
    render({ [Page.TEST]: <App />, [Page.ADMIN]: <AdminApp />, [Page.NOT_FOUND]: <NotFoundPage /> }[route.page] ?? <SiteApp />)
  }
}
