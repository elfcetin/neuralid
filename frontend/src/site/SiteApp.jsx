import Logo from '../brand/Logo';
import ThemeToggle from '../brand/ThemeToggle';
import LanguageToggle from '../i18n/LanguageToggle';
import { useLang, useText } from '../i18n/language';
import { useTheme } from '../theme';
import { CheckIcon, CrossIcon, ListIcon, ShieldIcon } from '../ui/icons';
import { STUDY, study } from '../study';
import { PROJECT } from './content';
import HeroArt from './HeroArt';
import StatsPanel from './StatsPanel';
import './site.css';

const TEST_URL = '/test';
const DEMO_URL = '/test?demo=1';
const N = STUDY.enrollSessions;
const MIN = STUDY.sessionMinutes;

// Bölüm kimlikleri (#nedir …) iki dilde aynı: bağlantılar dilden bağımsız
const TEXT = {
  tr: {
    heroArt: 'Yazma ritmi ve fare yörüngesini anlatan soyut çizim',
    skip: 'İçeriğe geç',
    home: 'NeuralID ana sayfa',
    navLabel: 'Bölümler',
    nav: ['Nedir', 'Kullanım alanları', 'Nasıl çalışır', 'İstatistikler', 'Gizlilik'],
    start: 'Teste başla',
    demo: 'Demo modunu dene',
    university: 'TED Üniversitesi',
    kind: 'Bitirme projesi',
    heroTitle: 'Davranışsal imzanızı oluşturun',
    heroLead: 'Herkes klavyeyi ve fareyi kendine özgü bir ritimle kullanır. NeuralID bu ritimden bir profil '
      + 'çıkarır ve şifre doğru olsa bile karşısındakinin gerçekten siz olup olmadığını tahmin eder.',
    heroNote: `Katılım gönüllüdür; şifrenizin kendisi kaydedilmez. Klavyeli bir bilgisayar ve fare ya da trackpad `
      + `gerekir; en az ${N} oturum, her biri yaklaşık ${MIN} dakika.`,
    whatEyebrow: 'Nedir',
    whatTitle: 'Davranışsal ve bilişsel imza',
    what: [
      <><strong>Davranışsal imza</strong>, bir kişinin cihazla nasıl etkileşim kurduğunun ölçülebilir izidir: tuşa basılı tutma süresi, iki tuş arasındaki geçiş, duraksamalar, fareyi hedefe götürürken çizilen yol.</>,
      <><strong>Bilişsel</strong> taraf, bu hareketlerin arkasındaki karar verme biçimidir: bir görevi okurken ne kadar beklendiği, hataların nasıl düzeltildiği. Şifre bilinebilir ya da çalınabilir; bu alışkanlıkları taklit etmek çok daha zordur.</>,
    ],
    usesEyebrow: 'Kullanım alanları',
    usesTitle: 'Şifrenin yetmediği yerler',
    uses: [
      { title: 'Hesap ele geçirme tespiti', text: 'Şifre doğru olsa bile yazış ritmi hesabın sahibine benzemiyorsa oturum şüpheli sayılır.' },
      { title: 'Sürekli kimlik doğrulama', text: 'Doğrulama yalnızca girişte bitmez; oturum boyunca klavye ve fare davranışı izlenebilir.' },
      { title: 'Bot tespiti', text: 'Makinenin ürettiği tuş vuruşları fazla düzenli ve hızlıdır; insan ritmindeki doğal dalgalanma yoktur.' },
    ],
    howEyebrow: 'Nasıl çalışır',
    howTitle: 'Dört adımda davranışsal profil',
    steps: [
      { title: 'Onay', text: 'Katılımcı çalışmayı okur, onay verir ve kendine özel bir katılımcı kodu alır.' },
      { title: 'Giriş', text: 'Kullanıcı adı ve şifre yazılır; tuşların kendisi değil, zamanlaması ölçülür.' },
      { title: 'Testler', text: 'Kısa testler sırayla yapılır; her biri ayrı bir davranış örneği toplar.' },
      { title: 'Profil ve karşılaştırma', text: `İlk ${N} oturumdan profil çıkarılır; sonraki oturumlar profille karşılaştırılıp risk skoru üretilir. Bir oturum yaklaşık ${MIN} dakika; oturumlar farklı günlerde yapılabilir.` },
    ],
    statsEyebrow: 'İstatistikler',
    statsTitle: 'Sistem şu ana kadar ne gördü?',
    statsLead: 'Veri toplama oturumlarından elde edilen anonim sayılar; demo oturumları sayılmaz. Tek bir kişiye ait değer gösterilmez.',
    privacyEyebrow: 'Gizlilik',
    privacyTitle: 'Neyi topluyoruz, neyi toplamıyoruz?',
    collect: 'Topluyoruz',
    collected: [
      'Tuş zamanlamaları: basılı tutma ve tuşlar arası süreler',
      'Kullanıcı adı ve şifre alanlarında yalnızca tuşun türü (harf, rakam…), tuşun kendisi değil',
      'Paragraf ve kod testlerinde basılan tuşlar (ekranda gösterilen metni yazarsınız)',
      'Fare hareketleri ve tıklamalar',
      'Ekran boyutu ve fare/trackpad seçimi',
      'Size verilen katılımcı kodu',
    ],
    notCollect: 'Toplamıyoruz',
    notCollected: [
      'Şifrenin kendisi (yalnızca güvenli özeti saklanır)',
      'Ad, e-posta, telefon gibi kimlik bilgileri',
      'IP adresi (uygulama kaydetmez; barındırma hizmetinin olağan erişim kayıtları kısa süre tutulur)',
      'Yapıştırılan metnin içeriği (yalnızca uzunluğu)',
    ],
    terms: 'Saklama ve haklarınız',
    team: 'Ekip',
    source: 'Kaynak kod',
    repo: 'GitHub deposu',
  },
  en: {
    heroArt: 'Abstract drawing of a typing rhythm and a mouse path',
    skip: 'Skip to content',
    home: 'NeuralID home',
    navLabel: 'Sections',
    nav: ['What it is', 'Uses', 'How it works', 'Statistics', 'Privacy'],
    start: 'Start the test',
    demo: 'Try demo mode',
    university: 'TED University',
    kind: 'Graduation project',
    heroTitle: 'Create your behavioural signature',
    heroLead: 'Everyone uses a keyboard and mouse with a rhythm of their own. NeuralID builds a profile from that '
      + 'rhythm and estimates whether the person typing is really you, even when the password is correct.',
    heroNote: `Taking part is voluntary; your password itself is never stored. You need a computer with a keyboard `
      + `and a mouse or trackpad; at least ${N} sessions of about ${MIN} minutes each.`,
    whatEyebrow: 'What it is',
    whatTitle: 'Behavioural and cognitive signature',
    what: [
      <>A <strong>behavioural signature</strong> is the measurable trace of how a person interacts with a device: how long keys are held, the gap between two keys, pauses, the path the mouse takes towards a target.</>,
      <>The <strong>cognitive</strong> side is the decision-making behind these movements: how long someone waits while reading a task, how mistakes are corrected. A password can be guessed or stolen; these habits are much harder to imitate.</>,
    ],
    usesEyebrow: 'Uses',
    usesTitle: 'Where a password is not enough',
    uses: [
      { title: 'Account takeover detection', text: 'Even with the right password, a session is flagged if the typing rhythm does not match the account owner.' },
      { title: 'Continuous authentication', text: 'Verification does not end at sign-in; keyboard and mouse behaviour can be followed throughout a session.' },
      { title: 'Bot detection', text: 'Machine-generated keystrokes are too regular and too fast; they lack the natural variation of human rhythm.' },
    ],
    howEyebrow: 'How it works',
    howTitle: 'A behavioural profile in four steps',
    steps: [
      { title: 'Consent', text: 'The participant reads about the study, gives consent and receives a personal participant code.' },
      { title: 'Sign-in', text: 'A username and password are typed; not the keys themselves but their timing is measured.' },
      { title: 'Tests', text: 'Short tests are done in order; each collects a different sample of behaviour.' },
      { title: 'Profile and comparison', text: `A profile is built from the first ${N} sessions; later sessions are compared with it and given a risk score. A session takes about ${MIN} minutes; sessions can be done on different days.` },
    ],
    statsEyebrow: 'Statistics',
    statsTitle: 'What has the system seen so far?',
    statsLead: 'Anonymous figures from data-collection sessions; demo sessions are not counted. No value belonging to a single person is shown.',
    privacyEyebrow: 'Privacy',
    privacyTitle: 'What we collect and what we don’t',
    collect: 'We collect',
    collected: [
      'Key timings: how long keys are held and the time between keys',
      'In the username and password fields, only the kind of key (letter, digit…), not the key itself',
      'Keys pressed in the paragraph and code tests (you type the text shown on screen)',
      'Mouse movements and clicks',
      'Screen size and your mouse/trackpad choice',
      'The participant code you are given',
    ],
    notCollect: 'We don’t collect',
    notCollected: [
      'Your password itself (only a secure hash is stored)',
      'Identity details such as name, e-mail or phone',
      'Your IP address (the app does not record it; the hosting service keeps its usual access logs for a short time)',
      'The content of pasted text (only its length)',
    ],
    terms: 'Retention and your rights',
    team: 'Team',
    source: 'Source code',
    repo: 'GitHub repository',
  },
};

const SECTIONS = ['#nedir', '#kullanim', '#nasil', '#istatistik', '#gizlilik'];
const USE_ICONS = [ShieldIcon, PulseIcon, CursorIcon];

function SiteApp() {
  const { theme, toggleTheme } = useTheme();
  const t = useText(TEXT);
  const { lang } = useLang();
  const terms = study(lang);
  return (
    <div className="site">
      <a className="skip-link" href="#icerik">{t.skip}</a>
      <header className="site-header">
        <div className="site-header-inner">
          <a className="site-home" href="/" aria-label={t.home}><Logo /></a>
          <nav className="site-nav" aria-label={t.navLabel}>
            {SECTIONS.map((href, i) => <a key={href} href={href}>{t.nav[i]}</a>)}
          </nav>
          <div className="site-header-tools">
            <LanguageToggle />
            <ThemeToggle theme={theme} onToggle={toggleTheme} />
            <a className="btn btn-primary btn-small" href={TEST_URL}>{t.start}</a>
          </div>
        </div>
      </header>

      <main id="icerik">
        <section className="site-hero" aria-labelledby="hero-title">
          <div className="site-container site-hero-inner">
            <div className="site-hero-copy">
              <p className="eyebrow">{t.university} · {t.kind}</p>
              <h1 id="hero-title">{t.heroTitle}</h1>
              <p className="site-hero-lead">{t.heroLead}</p>
              <div className="site-hero-actions">
                <a className="btn btn-primary btn-lg" href={TEST_URL}>{t.start}</a>
                <a className="btn btn-ghost btn-lg" href={DEMO_URL}>{t.demo}</a>
              </div>
              <p className="site-hero-note">{t.heroNote}</p>
            </div>
            <div className="site-hero-art"><HeroArt label={t.heroArt} /></div>
          </div>
        </section>

        <section id="nedir" className="site-section" aria-labelledby="nedir-title">
          <div className="site-container site-split">
            <header className="site-section-head">
              <p className="eyebrow">{t.whatEyebrow}</p>
              <h2 id="nedir-title">{t.whatTitle}</h2>
            </header>
            <div className="site-prose">
              {t.what.map((paragraph, i) => <p key={i}>{paragraph}</p>)}
            </div>
          </div>
        </section>

        <section id="kullanim" className="site-section site-section-tinted" aria-labelledby="kullanim-title">
          <div className="site-container">
            <header className="site-section-head site-section-head-center">
              <p className="eyebrow">{t.usesEyebrow}</p>
              <h2 id="kullanim-title">{t.usesTitle}</h2>
            </header>
            <ul className="site-cards">
              {t.uses.map(({ title, text }, i) => {
                const Icon = USE_ICONS[i];
                return (
                  <li key={title} className="card site-card">
                    <span className="site-card-icon" aria-hidden="true"><Icon size={22} /></span>
                    <h3>{title}</h3>
                    <p>{text}</p>
                  </li>
                );
              })}
            </ul>
          </div>
        </section>

        <section id="nasil" className="site-section" aria-labelledby="nasil-title">
          <div className="site-container">
            <header className="site-section-head site-section-head-center">
              <p className="eyebrow">{t.howEyebrow}</p>
              <h2 id="nasil-title">{t.howTitle}</h2>
            </header>
            <ol className="site-steps">
              {t.steps.map((step, i) => (
                <li key={step.title} className="site-step">
                  <span className="site-step-index" aria-hidden="true">{i + 1}</span>
                  <h3>{step.title}</h3>
                  <p>{step.text}</p>
                </li>
              ))}
            </ol>
          </div>
        </section>

        <section id="istatistik" className="site-section site-section-tinted" aria-labelledby="istatistik-title">
          <div className="site-container">
            <header className="site-section-head site-section-head-center">
              <p className="eyebrow">{t.statsEyebrow}</p>
              <h2 id="istatistik-title">{t.statsTitle}</h2>
              <p className="site-section-lead">{t.statsLead}</p>
            </header>
            <StatsPanel />
          </div>
        </section>

        <section id="gizlilik" className="site-section" aria-labelledby="gizlilik-title">
          <div className="site-container">
            <header className="site-section-head site-section-head-center">
              <p className="eyebrow">{t.privacyEyebrow}</p>
              <h2 id="gizlilik-title">{t.privacyTitle}</h2>
            </header>
            <div className="site-privacy">
              <div className="card site-privacy-card site-privacy-yes">
                <h3><span aria-hidden="true"><CheckIcon size={20} /></span>{t.collect}</h3>
                <ul>{t.collected.map((item) => <li key={item}>{item}</li>)}</ul>
              </div>
              <div className="card site-privacy-card site-privacy-no">
                <h3><span aria-hidden="true"><CrossIcon size={20} /></span>{t.notCollect}</h3>
                <ul>{t.notCollected.map((item) => <li key={item}>{item}</li>)}</ul>
              </div>
            </div>
            <div className="card site-privacy-terms">
              <h3>{t.terms}</h3>
              <p>{terms.retention}</p>
              <p>{terms.access}</p>
              <p>{terms.rights}</p>
            </div>
          </div>
        </section>
      </main>

      <footer className="site-footer">
        <div className="site-container site-footer-inner">
          <div>
            <Logo />
            <p className="site-footer-meta">{t.university} · {t.kind}</p>
          </div>
          <div>
            <p className="site-footer-title">{t.team}</p>
            <ul className="site-footer-team">{PROJECT.team.map((name) => <li key={name}>{name}</li>)}</ul>
          </div>
          <div>
            <p className="site-footer-title">{t.source}</p>
            <a className="site-footer-link" href={PROJECT.repository} target="_blank" rel="noreferrer">
              <ListIcon size={16} /> {t.repo}
            </a>
          </div>
        </div>
      </footer>
    </div>
  );
}

function PulseIcon(props) {
  return (
    <svg width={props.size} height={props.size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8"
      strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" focusable="false">
      <path d="M3 12h4l2.5-6 4 12 2.5-6H21" />
    </svg>
  );
}

function CursorIcon(props) {
  return (
    <svg width={props.size} height={props.size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8"
      strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" focusable="false">
      <path d="M5 3.5 18.5 10l-6 1.8-2.3 6.2L5 3.5Z" />
      <path d="m13 13 5 5" />
    </svg>
  );
}

export default SiteApp;
