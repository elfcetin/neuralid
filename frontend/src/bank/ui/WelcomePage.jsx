// Karşılama. Görsel tasarım sonraki adımda; şimdilik yalnızca akışın başı.
function WelcomePage({ onStart }) {
  return (
    <section className="bank-panel" aria-labelledby="welcome-title">
      <h2 id="welcome-title">Davranışsal test bataryası</h2>
      <p className="panel-lead">
        Bu çalışmada önce giriş yapacak, ardından kısa testleri sırayla tamamlayacaksınız. Amaç, kişilerin
        yazma ve fare kullanma alışkanlıklarından tanınıp tanınamayacağını incelemek.
      </p>
      <button type="button" className="btn-primary" onClick={onStart}>Başla</button>
    </section>
  );
}

export default WelcomePage;
