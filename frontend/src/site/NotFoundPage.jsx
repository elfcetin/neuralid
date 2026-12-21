import { useEffect } from 'react';
import Logo from '../brand/Logo';
import LanguageToggle from '../i18n/LanguageToggle';
import { useText } from '../i18n/language';
import './site.css';

const TEXT = {
  tr: {
    docTitle: 'Sayfa bulunamadı · NeuralID',
    home: 'NeuralID ana sayfa',
    title: 'Sayfa bulunamadı',
    text: 'Aradığınız adres yok ya da taşınmış. Bağlantıyı kontrol edin ya da ana sayfadan devam edin.',
    homeButton: 'Ana sayfa',
    start: 'Teste başla',
  },
  en: {
    docTitle: 'Page not found · NeuralID',
    home: 'NeuralID home page',
    title: 'Page not found',
    text: 'The address you are looking for does not exist or has moved. Check the link or continue from the home page.',
    homeButton: 'Home page',
    start: 'Start the test',
  },
};

// Bilinmeyen adres (routes.js NOT_FOUND): sade bir kart, ana sayfaya ve teste bağlantı
function NotFoundPage() {
  const t = useText(TEXT);
  useEffect(() => {
    document.title = t.docTitle;
  }, [t]);
  return (
    <div className="site not-found">
      <main className="not-found-card card">
        <div className="not-found-top">
          <a href="/" aria-label={t.home}><Logo /></a>
          <LanguageToggle />
        </div>
        <p className="eyebrow">404</p>
        <h1>{t.title}</h1>
        <p className="not-found-text">{t.text}</p>
        <div className="not-found-actions">
          <a className="btn btn-primary" href="/">{t.homeButton}</a>
          <a className="btn btn-ghost" href="/test">{t.start}</a>
        </div>
      </main>
    </div>
  );
}

export default NotFoundPage;
