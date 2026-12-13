import ResultButton from './ResultButton';

// Bitiş: transfer gönderildi (simülasyon). Veri toplama modunda her oturum burada biter.
function DonePage({ onRestart }) {
  return (
    <section className="bank-panel result result-done" aria-labelledby="done-title">
      <div className="result-icon" aria-hidden="true">✓</div>
      <h2 id="done-title">Transferiniz gönderildi</h2>
      <p>Bu bir simülasyondur; gerçek bir para transferi yapılmadı.</p>
      <p>Oturum tamamlandı. Katılımınız için teşekkürler.</p>
      <ResultButton onClick={onRestart}>Yeni oturum başlat</ResultButton>
    </section>
  );
}

export default DonePage;
