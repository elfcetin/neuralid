// Karşılama: çalışmanın ne olduğu, kısaca nasıl ilerlediği ve "Başla". Onam bir sonraki ekranda.
const STEPS = [
  {
    title: 'Onam ve katılımcı kodu',
    text: 'Çalışmayı okuyup onay verirsiniz; adınız yerine araştırmacının verdiği kod kullanılır.',
  },
  {
    title: 'Giriş',
    text: 'Bir kullanıcı adı ve şifreyle giriş yaparsınız. Şifrenin kendisi değil, yazılış ritmi ölçülür.',
  },
  {
    title: 'Kısa testler',
    text: 'Testleri sırayla tamamlarsınız. Doğru ya da yanlış cevap yok; her zamanki gibi davranmanız yeterli.',
  },
];

function WelcomePage({ onStart }) {
  return (
    <section className="welcome" aria-labelledby="welcome-title">
      <div className="card welcome-card">
        <p className="eyebrow">Araştırma çalışması</p>
        <h2 id="welcome-title" className="welcome-title">Davranışsal test bataryası</h2>
        <p className="welcome-lead">
          NeuralID, insanların klavye ve fareyi kullanma biçiminden tanınıp tanınamayacağını inceleyen bir
          araştırma uygulamasıdır. Ne yazdığınıza değil, nasıl yazdığınıza bakar: tuşlara basma zamanlaması
          ve fare hareketleri.
        </p>

        <ol className="welcome-steps">
          {STEPS.map((step, i) => (
            <li key={step.title} className="welcome-step">
              <span className="welcome-step-index" aria-hidden="true">{i + 1}</span>
              <div>
                <p className="welcome-step-title">{step.title}</p>
                <p className="welcome-step-text">{step.text}</p>
              </div>
            </li>
          ))}
        </ol>

        <div className="welcome-actions">
          <button type="button" className="btn btn-primary btn-lg" onClick={onStart}>Başla</button>
          <p className="welcome-note">Katılım gönüllüdür; istediğiniz an ayrılabilirsiniz.</p>
        </div>
      </div>
    </section>
  );
}

export default WelcomePage;
