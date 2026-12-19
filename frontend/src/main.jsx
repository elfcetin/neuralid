import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './styles/tokens.css'
import './index.css'
import './styles/components.css'
import App from './App.jsx'
import AdminApp from './admin/AdminApp.jsx'

// /admin: analist paneli; /onizleme: ekran önizlemesi (yalnızca geliştirme sunucusu);
// diğer her adres katılımcı uygulaması
const path = window.location.pathname.replace(/\/+$/, '')
const root = createRoot(document.getElementById('root'))
const render = (element) => root.render(<StrictMode>{element}</StrictMode>)

if (import.meta.env.DEV && path === '/onizleme') {
  import('./preview/PreviewApp.jsx').then(({ default: PreviewApp }) => render(<PreviewApp />))
} else {
  render(path === '/admin' ? <AdminApp /> : <App />)
}
