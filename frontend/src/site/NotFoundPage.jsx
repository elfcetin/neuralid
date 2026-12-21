import { useEffect } from 'react';
import Logo from '../brand/Logo';
import './site.css';

// Bilinmeyen adres (routes.js NOT_FOUND): sade bir kart, ana sayfaya ve teste bağlantı
function NotFoundPage() {
  useEffect(() => {
    document.title = 'Sayfa bulunamadı · NeuralID';
  }, []);
  return (
    <div className="site not-found">
      <main className="not-found-card card">
        <a href="/" aria-label="NeuralID ana sayfa"><Logo /></a>
        <p className="eyebrow">404</p>
        <h1>Sayfa bulunamadı</h1>
        <p className="not-found-text">Aradığınız adres yok ya da taşınmış. Bağlantıyı kontrol edin ya da ana sayfadan devam edin.</p>
        <div className="not-found-actions">
          <a className="btn btn-primary" href="/">Ana sayfa</a>
          <a className="btn btn-ghost" href="/test">Teste başla</a>
        </div>
      </main>
    </div>
  );
}

export default NotFoundPage;
