import { useState } from 'react';
import { STUDY } from '../../study';
import { isDesktopCapable } from '../device';

// Karşılama: çalışmanın ne olduğu, kısaca nasıl ilerlediği, kaç oturum sürdüğü ve "Başla". Onam bir
// sonraki ekranda. Telefon/tablette (dokunmatik ya da dar ekran) test başlatılmaz: bilgisayarda açılması
// istenir, bağlantı kopyalanabilir.
const STEPS = [
  {
    title: 'Onam ve katılımcı kodu',
    text: 'Çalışmayı okuyup onay verirsiniz; adınız yerine size verilen bir katılımcı kodu kullanılır.',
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

function WelcomePage({ onStart, desktop = isDesktopCapable() }) {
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

        <div className="callout callout-info welcome-sessions" role="note">
          <p>
          Çalışma <strong>en az {STUDY.enrollSessions} oturumdan</strong> oluşur; her oturum yaklaşık{' '}
          {STUDY.sessionMinutes} dakika. Oturumları farklı gün ya da saatlerde yapabilirsiniz. Klavyeli bir
          bilgisayar ve fare ya da trackpad gerekir.
          </p>
        </div>

        {desktop ? (
          <div className="welcome-actions">
            <button type="button" className="btn btn-primary btn-lg" onClick={onStart}>Başla</button>
            <p className="welcome-note">Katılım gönüllüdür; istediğiniz an ayrılabilirsiniz.</p>
          </div>
        ) : <DesktopOnly />}
      </div>
    </section>
  );
}

// Telefon/tablet: testler ekran klavyesi ve dokunmayla anlamsız olur
function DesktopOnly() {
  const [copied, setCopied] = useState(false);
  const url = window.location.href;

  async function copy() {
    try {
      await navigator.clipboard.writeText(url);
      setCopied(true);
    } catch {
      setCopied(false);
    }
  }

  return (
    <div className="callout callout-warning welcome-desktop" role="alert">
      <p>
        <strong>Bu çalışma bilgisayarda yapılır.</strong> Testler klavye ve fare/trackpad ile ölçülür; telefon
        ya da tablette yapılamaz. Bağlantıyı bilgisayarınızda açın.
      </p>
      <p className="welcome-desktop-url">{url}</p>
      <button type="button" className="btn btn-ghost" onClick={copy}>
        {copied ? 'Kopyalandı' : 'Bağlantıyı kopyala'}
      </button>
    </div>
  );
}

export default WelcomePage;
