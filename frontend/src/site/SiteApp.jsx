import Logo from '../brand/Logo';
import ThemeToggle from '../brand/ThemeToggle';
import { useTheme } from '../theme';
import { CheckIcon, CrossIcon, ListIcon, ShieldIcon } from '../ui/icons';
import { STUDY } from '../study';
import { PROJECT } from './content';
import HeroArt from './HeroArt';
import StatsPanel from './StatsPanel';
import './site.css';

const TEST_URL = '/test';
const DEMO_URL = '/test?demo=1';

const NAV = [
  { href: '#nedir', label: 'Nedir' },
  { href: '#kullanim', label: 'Kullanım alanları' },
  { href: '#nasil', label: 'Nasıl çalışır' },
  { href: '#istatistik', label: 'İstatistikler' },
  { href: '#gizlilik', label: 'Gizlilik' },
];

const USES = [
  {
    title: 'Hesap ele geçirme tespiti',
    text: 'Şifre doğru olsa bile yazış ritmi hesabın sahibine benzemiyorsa oturum şüpheli sayılır.',
    Icon: ShieldIcon,
  },
  {
    title: 'Sürekli kimlik doğrulama',
    text: 'Doğrulama yalnızca girişte bitmez; oturum boyunca klavye ve fare davranışı izlenebilir.',
    Icon: PulseIcon,
  },
  {
    title: 'Bot tespiti',
    text: 'Makinenin ürettiği tuş vuruşları fazla düzenli ve hızlıdır; insan ritmindeki doğal dalgalanma yoktur.',
    Icon: CursorIcon,
  },
];

const STEPS = [
  { title: 'Onay', text: 'Katılımcı çalışmayı okur, onay verir ve kendine özel bir katılımcı kodu alır.' },
  { title: 'Giriş', text: 'Kullanıcı adı ve şifre yazılır; tuşların kendisi değil, zamanlaması ölçülür.' },
  { title: 'Testler', text: 'Kısa testler sırayla yapılır; her biri ayrı bir davranış örneği toplar.' },
  {
    title: 'Profil ve karşılaştırma',
    text: `İlk ${STUDY.enrollSessions} oturumdan profil çıkarılır; sonraki oturumlar profille karşılaştırılıp risk skoru üretilir. `
      + `Bir oturum yaklaşık ${STUDY.sessionMinutes} dakika; oturumlar farklı günlerde yapılabilir.`,
  },
];

function SiteApp() {
  const { theme, toggleTheme } = useTheme();
  return (
    <div className="site">
      <a className="skip-link" href="#icerik">İçeriğe geç</a>
      <header className="site-header">
        <div className="site-header-inner">
          <a className="site-home" href="/" aria-label="NeuralID ana sayfa"><Logo /></a>
          <nav className="site-nav" aria-label="Bölümler">
            {NAV.map((item) => <a key={item.href} href={item.href}>{item.label}</a>)}
          </nav>
          <div className="site-header-tools">
            <ThemeToggle theme={theme} onToggle={toggleTheme} />
            <a className="btn btn-primary btn-small" href={TEST_URL}>Teste başla</a>
          </div>
        </div>
      </header>

      <main id="icerik">
        <section className="site-hero" aria-labelledby="hero-title">
          <div className="site-container site-hero-inner">
            <div className="site-hero-copy">
              <p className="eyebrow">{PROJECT.university} · {PROJECT.kind}</p>
              <h1 id="hero-title">Davranışsal imzanızı oluşturun</h1>
              <p className="site-hero-lead">
                Herkes klavyeyi ve fareyi kendine özgü bir ritimle kullanır. NeuralID bu ritimden bir profil
                çıkarır ve şifre doğru olsa bile karşısındakinin gerçekten siz olup olmadığını tahmin eder.
              </p>
              <div className="site-hero-actions">
                <a className="btn btn-primary btn-lg" href={TEST_URL}>Teste başla</a>
                <a className="btn btn-ghost btn-lg" href={DEMO_URL}>Demo modunu dene</a>
              </div>
              <p className="site-hero-note">
                Katılım gönüllüdür; şifrenizin kendisi kaydedilmez. Klavyeli bir bilgisayar ve fare ya da trackpad
                gerekir; en az {STUDY.enrollSessions} oturum, her biri yaklaşık {STUDY.sessionMinutes} dakika.
              </p>
            </div>
            <div className="site-hero-art"><HeroArt /></div>
          </div>
        </section>

        <section id="nedir" className="site-section" aria-labelledby="nedir-title">
          <div className="site-container site-split">
            <header className="site-section-head">
              <p className="eyebrow">Nedir</p>
              <h2 id="nedir-title">Davranışsal ve bilişsel imza</h2>
            </header>
            <div className="site-prose">
              <p>
                <strong>Davranışsal imza</strong>, bir kişinin cihazla nasıl etkileşim kurduğunun ölçülebilir
                izidir: tuşa basılı tutma süresi, iki tuş arasındaki geçiş, duraksamalar, fareyi hedefe
                götürürken çizilen yol.
              </p>
              <p>
                <strong>Bilişsel</strong> taraf, bu hareketlerin arkasındaki karar verme biçimidir: bir
                görevi okurken ne kadar beklendiği, hataların nasıl düzeltildiği. Şifre bilinebilir ya da
                çalınabilir; bu alışkanlıkları taklit etmek çok daha zordur.
              </p>
            </div>
          </div>
        </section>

        <section id="kullanim" className="site-section site-section-tinted" aria-labelledby="kullanim-title">
          <div className="site-container">
            <header className="site-section-head site-section-head-center">
              <p className="eyebrow">Kullanım alanları</p>
              <h2 id="kullanim-title">Şifrenin yetmediği yerler</h2>
            </header>
            <ul className="site-cards">
              {USES.map(({ title, text, Icon }) => (
                <li key={title} className="card site-card">
                  <span className="site-card-icon" aria-hidden="true"><Icon size={22} /></span>
                  <h3>{title}</h3>
                  <p>{text}</p>
                </li>
              ))}
            </ul>
          </div>
        </section>

        <section id="nasil" className="site-section" aria-labelledby="nasil-title">
          <div className="site-container">
            <header className="site-section-head site-section-head-center">
              <p className="eyebrow">Nasıl çalışır</p>
              <h2 id="nasil-title">Dört adımda davranışsal profil</h2>
            </header>
            <ol className="site-steps">
              {STEPS.map((step, i) => (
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
              <p className="eyebrow">İstatistikler</p>
              <h2 id="istatistik-title">Sistem şu ana kadar ne gördü?</h2>
              <p className="site-section-lead">
                Veri toplama oturumlarından elde edilen anonim sayılar; demo oturumları sayılmaz. Tek bir kişiye ait değer gösterilmez.
              </p>
            </header>
            <StatsPanel />
          </div>
        </section>

        <section id="gizlilik" className="site-section" aria-labelledby="gizlilik-title">
          <div className="site-container">
            <header className="site-section-head site-section-head-center">
              <p className="eyebrow">Gizlilik</p>
              <h2 id="gizlilik-title">Neyi topluyoruz, neyi toplamıyoruz?</h2>
            </header>
            <div className="site-privacy">
              <div className="card site-privacy-card site-privacy-yes">
                <h3><span aria-hidden="true"><CheckIcon size={20} /></span>Topluyoruz</h3>
                <ul>
                  <li>Tuş zamanlamaları: basılı tutma ve tuşlar arası süreler</li>
                  <li>Kullanıcı adı ve şifre alanlarında yalnızca tuşun türü (harf, rakam…), tuşun kendisi değil</li>
                  <li>Paragraf ve kod testlerinde basılan tuşlar (ekranda gösterilen metni yazarsınız)</li>
                  <li>Fare hareketleri ve tıklamalar</li>
                  <li>Ekran boyutu ve fare/trackpad seçimi</li>
                  <li>Size verilen katılımcı kodu</li>
                </ul>
              </div>
              <div className="card site-privacy-card site-privacy-no">
                <h3><span aria-hidden="true"><CrossIcon size={20} /></span>Toplamıyoruz</h3>
                <ul>
                  <li>Şifrenin kendisi (yalnızca güvenli özeti saklanır)</li>
                  <li>Ad, e-posta, telefon gibi kimlik bilgileri</li>
                  <li>IP adresi (uygulama kaydetmez; barındırma hizmetinin olağan erişim kayıtları kısa süre tutulur)</li>
                  <li>Yapıştırılan metnin içeriği (yalnızca uzunluğu)</li>
                </ul>
              </div>
            </div>
            <div className="card site-privacy-terms">
              <h3>Saklama ve haklarınız</h3>
              <p>{STUDY.retention}</p>
              <p>{STUDY.access}</p>
              <p>{STUDY.rights}</p>
            </div>
          </div>
        </section>
      </main>

      <footer className="site-footer">
        <div className="site-container site-footer-inner">
          <div>
            <Logo />
            <p className="site-footer-meta">{PROJECT.university} · {PROJECT.kind}</p>
          </div>
          <div>
            <p className="site-footer-title">Ekip</p>
            <ul className="site-footer-team">{PROJECT.team.map((name) => <li key={name}>{name}</li>)}</ul>
          </div>
          <div>
            <p className="site-footer-title">Kaynak kod</p>
            <a className="site-footer-link" href={PROJECT.repository} target="_blank" rel="noreferrer">
              <ListIcon size={16} /> GitHub deposu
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
