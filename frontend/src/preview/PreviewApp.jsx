// Yalnızca geliştirme sunucusunda: /onizleme?ekran=<ad>. Ekranları sahte verilerle tek tek gösterir;
// gerçek akışta ulaşması zor olanlar (dolu test listesi, TestFrame, demo sonuçları, SMS) dahil.
// main.jsx bunu import.meta.env.DEV ile yükler: üretim derlemesine girmez. Giriş/kayıt formları
// gönderilirse gerçek API'ye gider; önizlemede göndermeye gerek yok.
import { useState } from 'react';
import Logo from '../brand/Logo';
import { Mode } from '../bank/flow';
import AppHeader from '../bank/ui/AppHeader';
import ConsentPage from '../bank/ui/ConsentPage';
import DonePage from '../bank/ui/DonePage';
import LoginPage from '../bank/ui/LoginPage';
import RegisterPage from '../bank/ui/RegisterPage';
import StepUpPage from '../bank/ui/StepUpPage';
import TestFrame from '../bank/ui/TestFrame';
import TestListPage from '../bank/ui/TestListPage';
import ParagraphTest from '../bank/tests/ParagraphTest';
import SliderTest from '../bank/tests/mouse/SliderTest';
import TargetTest from '../bank/tests/mouse/TargetTest';
import TraceTest from '../bank/tests/mouse/TraceTest';
import DigitCodeTest from '../bank/tests/code/DigitCodeTest';
import StroopTest from '../bank/tests/stroop/StroopTest';
import WelcomePage from '../bank/ui/WelcomePage';
import '../bank/bank.css';
import './preview.css';

const noop = () => {};

// Fare testleri henüz bataryada değil (Aşama A): "Devam"a basınca kayıt sunucuya gitmez, burada özetlenir
// İçerik dili (paragraf, Stroop) önizlemede ?icerik=en ile seçilir; arayüz dili ?lang= ile
// Bitiş ekranının "Profiliniz" kartı için sahte ilerleme (finish cevabındaki profile)
const DONE_TESTS = ['PARAGRAPH', 'DIGIT_CODE', 'MOUSE_TARGET', 'STROOP'];
const STROOP_SKIPPED = [{ test: 'STROOP', completedSessions: 2, skippedThisSession: true }];
const progress = (done, over = {}) => ({
  completedSessions: done, requiredSessions: 5, profileReady: false, completedNow: false, incompleteTests: [], ...over,
});
const contentLanguage = () => (new URLSearchParams(window.location.search).get('icerik') === 'en' ? 'en' : 'tr');

function MousePreview({ Test, ...props }) {
  const [recording, setRecording] = useState(null);
  if (!recording) return <Test index={1} total={3} onComplete={setRecording} {...props} />;
  const counts = Object.entries(recording.events.reduce((acc, e) => ({ ...acc, [e.eventType]: (acc[e.eventType] ?? 0) + 1 }), {}));
  return (
    <section className="panel panel-wide" aria-labelledby="mouse-preview-title">
      <header className="panel-head">
        <p className="eyebrow">Önizleme · gönderilmedi</p>
        <h2 id="mouse-preview-title">{recording.task}: {recording.events.length} olay</h2>
      </header>
      <p className="field-hint">{recording.events[0]?.value}</p>
      <ul>{counts.map(([type, n]) => <li key={type}><code>{type}</code>: {n}</li>)}</ul>
      <div className="panel-actions">
        <button type="button" className="btn btn-primary" onClick={() => setRecording(null)}>Yeniden dene</button>
      </div>
    </section>
  );
}

const RISK = {
  score: 620, segmentScore: 3.4, action: 'STEP_UP', stepUpPassed: false, stepUpAt: 500, blockAt: 800,
  reasons: [
    { kind: 'FEATURE', segments: ['LOGIN'], feature: 'pwd_flightMeanMs', text: 'Şifre yazma ritmi: 212 ms, profilde 118 ms (4,7 MAD uzak)' },
    { kind: 'RULE', segments: ['LOGIN'], rule: 'PASSWORD_HESITATION', points: 150, text: 'Giriş: Şifreye başlamadan 9,2 sn beklendi' },
  ],
  segments: [
    { segment: 'LOGIN', profileStatus: 'SCORED', behaviorScore: 3.4, segmentRisk: 567, rulePoints: 150, riskScore: 620, action: 'STEP_UP' },
    { segment: 'PARAGRAPH', profileStatus: 'SCORED', behaviorScore: 1.2, segmentRisk: 140, rulePoints: 0, riskScore: 410, action: 'ALLOW' },
    { segment: 'DIGIT_CODE', profileStatus: 'SCORED', behaviorScore: 1.8, segmentRisk: 260, rulePoints: 0, riskScore: 380, action: 'ALLOW' },
    { segment: 'STROOP', profileStatus: 'ENROLLING', behaviorScore: null, segmentRisk: null, rulePoints: 0, riskScore: 350, action: 'ALLOW' },
  ],
};

const TESTS = ['Tepki süresi', 'Metin kopyalama', 'Fare hedefleri', 'Sayı dizisi', 'Serbest yazı'];

const SCREENS = [
  { key: 'karsilama', label: 'Karşılama', render: () => <WelcomePage onStart={noop} /> },
  { key: 'onam', label: 'Onam', render: () => <ConsentPage onAccept={noop} /> },
  {
    key: 'giris', label: 'Giriş',
    render: () => <LoginPage actorCode="P07" consentGiven mode={Mode.DEMO} onLoggedIn={noop} onShowRegister={noop} />,
  },
  {
    key: 'giris-bildirim', label: 'Giriş (kayıt sonrası)',
    render: () => (
      <LoginPage actorCode="P07" consentGiven mode={Mode.DEMO} onLoggedIn={noop} onShowRegister={noop}
        notice="Hesabınız oluşturuldu. Şimdi P07 kullanıcı adı ve şifrenizle giriş yapın." />
    ),
  },
  { key: 'kayit', label: 'Kayıt', render: () => <RegisterPage actorCode="P07" consentGiven onRegistered={noop} onShowLogin={noop} /> },
  {
    key: 'testler-bos', label: 'Test listesi (boş)',
    render: () => <TestListPage tests={[]} completedCount={0} next={null} onStart={noop} onFinish={noop} />,
  },
  {
    key: 'testler', label: 'Test listesi (2/5)',
    render: () => <TestListPage tests={TESTS} completedCount={2} next={TESTS[2]} onStart={noop} onFinish={noop} />,
  },
  {
    key: 'testler-bitti', label: 'Test listesi (bitti)',
    render: () => <TestListPage tests={TESTS} completedCount={5} next={null} onStart={noop} onFinish={noop} />,
  },
  {
    key: 'test', label: 'TestFrame',
    render: () => (
      <TestFrame title="Metin kopyalama" index={2} total={5} onContinue={noop}
        instructions={(
          <>
            <p>Ekranda görünen kısa metni aşağıdaki alana aynen yazın.</p>
            <p>Hız yarışı değil: her zamanki yazma hızınızla yazmanız yeterli.</p>
          </>
        )}>
        <p className="panel-lead">Örnek içerik: test bileşeni buraya gelir.</p>
        <textarea className="text-input" rows={4} aria-label="Örnek alan" />
      </TestFrame>
    ),
  },
  {
    key: 'paragraf', label: 'Test: paragraf yazma',
    // Metnin asıl kaynağı backend (ParagraphFeatureExtractor.TEXT); önizlemede kısaltılmış örnek
    render: () => (
      <ParagraphTest index={1} total={3} onComplete={noop} language={contentLanguage()}
        content={contentLanguage() === 'en' ? 'We met at the station and walked to the old harbour together.' : 'Sabah erkenden kalkıp pencereyi açtım. Hava serin, sokaklar henüz sessizdi.'} />
    ),
  },
  {
    key: 'kod', label: 'Test: kod girişi',
    // Kodların asıl kaynağı backend (DigitCodeFeatureExtractor.CODES)
    render: () => <DigitCodeTest index={2} total={7} onComplete={noop} content="736431 215208 544060" />,
  },
  { key: 'fare-hedef', label: 'Test: hedef tıklama', render: () => <MousePreview Test={TargetTest} askDevice /> },
  { key: 'fare-slider', label: 'Test: kaydırıcı', render: () => <MousePreview Test={SliderTest} /> },
  { key: 'fare-cizgi', label: 'Test: çizgi takibi', render: () => <MousePreview Test={TraceTest} /> },
  { key: 'stroop', label: 'Test: Stroop', render: () => <MousePreview Test={StroopTest} language={contentLanguage()} /> },
  { key: 'bitis', label: 'Bitiş: 1. oturum', render: () => <DonePage completed={DONE_TESTS} actorCode="NID-7K3QP" profile={progress(1)} onRestart={noop} /> },
  {
    key: 'bitis-stroop', label: 'Bitiş: Stroop atlandı (3. oturum)',
    render: () => <DonePage completed={DONE_TESTS.filter((x) => x !== 'STROOP')} actorCode="NID-7K3QP" profile={progress(3, { incompleteTests: STROOP_SKIPPED })} onRestart={noop} />,
  },
  {
    key: 'bitis-olustu', label: 'Bitiş: 5. oturum, profil oluştu',
    render: () => <DonePage completed={DONE_TESTS} actorCode="NID-7K3QP" profile={progress(5, { profileReady: true, completedNow: true })} onRestart={noop} />,
  },
  { key: 'sonuc-allow', label: 'Sonuç: Kimlik doğrulandı', render: () => <DonePage verdict="ALLOW" reasons={[]} segments={RISK.segments} profile={progress(2)} onRestart={noop} /> },
  { key: 'sonuc-stepup', label: 'Sonuç: Şüpheli', render: () => <DonePage verdict="STEP_UP" reasons={RISK.reasons} segments={RISK.segments} onRestart={noop} /> },
  {
    key: 'sonuc-block', label: 'Sonuç: Reddedildi',
    render: () => <DonePage verdict="BLOCK" reasons={[RISK.reasons[1], { ...RISK.reasons[0], kind: 'PEAK' }]} onRestart={noop} />,
  },
  {
    key: 'sms', label: 'SMS (kapalı)',
    render: () => (
      <StepUpPage bankSessionId="onizleme" onVerified={noop} onBlocked={noop}
        challenge={{ challengeId: 'c1', simulatedCode: '482913', expiresAt: '' }} />
    ),
  },
  {
    key: 'hata', label: 'Hata',
    render: () => (
      <section className="panel" role="alert">
        <header className="panel-head"><h2>Bir sorun oluştu</h2></header>
        <p className="callout callout-danger">Sunucuya ulaşılamadı. Bağlantınızı kontrol edip tekrar deneyin.</p>
        <div className="panel-actions"><button type="button" className="btn btn-primary btn-lg">Başa dön</button></div>
      </section>
    ),
  },
];

function PreviewApp() {
  const params = new URLSearchParams(window.location.search);
  const current = SCREENS.find((s) => s.key === params.get('ekran')) ?? SCREENS[0];
  const demo = params.get('mod') !== 'toplama';
  return (
    <div className="app">
      <AppHeader mode={demo ? Mode.DEMO : Mode.COLLECTION} actorCode="P07" signedIn
        risk={demo ? RISK : null} onChangeParticipant={noop} onLogout={noop} />
      <nav className="preview-nav" aria-label="Önizleme ekranları">
        <span className="preview-nav-title"><Logo /> önizleme</span>
        {SCREENS.map((s) => (
          <a key={s.key} href={`?ekran=${s.key}${demo ? '' : '&mod=toplama'}`}
            aria-current={s === current ? 'page' : undefined}>{s.label}</a>
        ))}
        <a href={`?ekran=${current.key}${demo ? '&mod=toplama' : ''}`}>
          {demo ? 'Başlık: veri toplama modu' : 'Başlık: demo modu'}
        </a>
      </nav>
      <main className="app-main">{current.render()}</main>
    </div>
  );
}

export default PreviewApp;
