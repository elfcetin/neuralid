import { useState } from 'react';
import { useText } from '../../i18n/language';
import { STUDY } from '../../study';
import { isDesktopCapable } from '../device';

// Karşılama: çalışmanın ne olduğu, kısaca nasıl ilerlediği, kaç oturum sürdüğü ve "Başla". Onam bir
// sonraki ekranda. Telefon/tablette (dokunmatik ya da dar ekran) test başlatılmaz: bilgisayarda açılması
// istenir, bağlantı kopyalanabilir.
const TEXT = {
  tr: {
    eyebrow: 'Araştırma çalışması',
    title: 'Davranışsal test bataryası',
    lead: 'NeuralID, insanların klavye ve fareyi kullanma biçiminden tanınıp tanınamayacağını inceleyen bir '
      + 'araştırma uygulamasıdır. Ne yazdığınıza değil, nasıl yazdığınıza bakar: tuşlara basma zamanlaması '
      + 've fare hareketleri.',
    steps: [
      { title: 'Onam ve katılımcı kodu', text: 'Çalışmayı okuyup onay verirsiniz; adınız yerine size verilen bir katılımcı kodu kullanılır.' },
      { title: 'Giriş', text: 'Bir kullanıcı adı ve şifreyle giriş yaparsınız. Şifrenin kendisi değil, yazılış ritmi ölçülür.' },
      { title: 'Kısa testler', text: 'Testleri sırayla tamamlarsınız. Doğru ya da yanlış cevap yok; her zamanki gibi davranmanız yeterli.' },
    ],
    sessions: (n, m) => <>Çalışma <strong>en az {n} oturumdan</strong> oluşur; her oturum yaklaşık {m} dakika. Oturumları farklı gün ya da saatlerde yapabilirsiniz. Klavyeli bir bilgisayar ve fare ya da trackpad gerekir.</>,
    start: 'Başla',
    note: 'Katılım gönüllüdür; istediğiniz an ayrılabilirsiniz.',
    desktopTitle: 'Bu çalışma bilgisayarda yapılır.',
    desktopText: 'Testler klavye ve fare/trackpad ile ölçülür; telefon ya da tablette yapılamaz. Bağlantıyı bilgisayarınızda açın.',
    copy: 'Bağlantıyı kopyala',
    copied: 'Kopyalandı',
  },
  en: {
    eyebrow: 'Research study',
    title: 'Behavioural test battery',
    lead: 'NeuralID is a research application that studies whether people can be recognised by the way they '
      + 'use a keyboard and mouse. It looks at how you type, not what you type: key timings and mouse movements.',
    steps: [
      { title: 'Consent and participant code', text: 'You read about the study and give consent; a participant code is used instead of your name.' },
      { title: 'Sign-in', text: 'You sign in with a username and password. Not the password itself but the rhythm of typing it is measured.' },
      { title: 'Short tests', text: 'You complete the tests in order. There are no right or wrong answers; just behave as you normally would.' },
    ],
    sessions: (n, m) => <>The study takes <strong>at least {n} sessions</strong> of about {m} minutes each. You can do them on different days or at different times. You need a computer with a keyboard and a mouse or trackpad.</>,
    start: 'Start',
    note: 'Taking part is voluntary; you can stop at any time.',
    desktopTitle: 'This study is done on a computer.',
    desktopText: 'The tests are measured with a keyboard and mouse/trackpad; they cannot be done on a phone or tablet. Open the link on your computer.',
    copy: 'Copy link',
    copied: 'Copied',
  },
};

function WelcomePage({ onStart, desktop = isDesktopCapable() }) {
  const t = useText(TEXT);
  return (
    <section className="welcome" aria-labelledby="welcome-title">
      <div className="card welcome-card">
        <p className="eyebrow">{t.eyebrow}</p>
        <h2 id="welcome-title" className="welcome-title">{t.title}</h2>
        <p className="welcome-lead">{t.lead}</p>

        <ol className="welcome-steps">
          {t.steps.map((step, i) => (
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
          <p>{t.sessions(STUDY.enrollSessions, STUDY.sessionMinutes)}</p>
        </div>

        {desktop ? (
          <div className="welcome-actions">
            <button type="button" className="btn btn-primary btn-lg" onClick={onStart}>{t.start}</button>
            <p className="welcome-note">{t.note}</p>
          </div>
        ) : <DesktopOnly t={t} />}
      </div>
    </section>
  );
}

// Telefon/tablet: testler ekran klavyesi ve dokunmayla anlamsız olur
function DesktopOnly({ t }) {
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
      <p><strong>{t.desktopTitle}</strong> {t.desktopText}</p>
      <p className="welcome-desktop-url">{url}</p>
      <button type="button" className="btn btn-ghost" onClick={copy}>{copied ? t.copied : t.copy}</button>
    </div>
  );
}

export default WelcomePage;
