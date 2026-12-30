import { useEffect, useRef, useState } from 'react';
import { sendBufferedEvents } from './logging/EventBuffer';
import { Logger } from './logging/Logger';
import * as bankApi from './services/bankApi';
import { errorMessage } from './bank/errors';
import { useLang, useText } from './i18n/language';
import { Mode, Screen, modeFromSearch, nextTest, routeAfterSegment, segmentLabel } from './bank/flow';
import { RECORDS_OWN_EVENTS, TEST_COMPONENTS } from './bank/tests';
import { toLogEvents } from './bank/tests/mouse/recorder';
import AppHeader from './bank/ui/AppHeader';
import ConsentPage from './bank/ui/ConsentPage';
import DonePage from './bank/ui/DonePage';
import LoginPage from './bank/ui/LoginPage';
import RegisterPage from './bank/ui/RegisterPage';
import StepUpPage from './bank/ui/StepUpPage';
import TestListPage from './bank/ui/TestListPage';
import WelcomePage from './bank/ui/WelcomePage';
import './bank/bank.css';

// ?demo=1: risk göstergesi ve demo sonucu açık. Yoksa veri toplama modu: kararlar yalnızca sunucuda
// kaydedilir, akış hiç kesilmez. Sayfa yüklenirken bir kez okunur.
const MODE = modeFromSearch(window.location.search);

const TEXT = {
  tr: {
    incompatible: 'Sunucu bu arayüzün sürümüyle uyumsuz (giriş cevabında test listesi yok). '
      + 'Backend güncel kodla yeniden başlatılmalı.',
    noUi: (name) => `Bu test için arayüz yok: ${name}`,
    errorTitle: 'Bir sorun oluştu',
    back: 'Başa dön',
  },
  en: {
    incompatible: 'The server does not match this version of the app (no test list in the sign-in response). '
      + 'The backend must be restarted with the current code.',
    noUi: (name) => `There is no interface for this test: ${name}`,
    errorTitle: 'Something went wrong',
    back: 'Back to start',
  },
};

const INITIAL = {
  screen: Screen.WELCOME,
  actorCode: null,        // klavyedeki kişinin kendi kodu (onay ekranı)
  consentGiven: false,    // onay ekranındaki açık onay; kayıt ve giriş isteğiyle gider
  skipStroop: false,      // onay ekranında "Renk görme güçlüğüm var": giriş isteğiyle gider, Stroop atlanır
  username: null,         // giriş yapılan hesap (hesap sahibinin kodu)
  bankSessionId: null,
  tests: [],              // LOGIN'den sonra sırayla yapılacak testler (giriş cevabı)
  stepUpEnabled: false,   // sunucuda SMS doğrulaması açık mı (giriş cevabı)
  completedTests: 0,
  segmentSessionId: null, // açık test segmenti
  segmentContent: null,   // açık testin içeriği (segment açılış cevabındaki content; ör. paragraf)
  segmentSeenBefore: false, // kişi bu testi daha önce bitirdi mi (Stroop alıştırması yalnızca ilk seferde)
  segmentLanguage: null,  // içeriğin dili ("tr" / "en", hesaba bağlı; dilden bağımsız testlerde null)
  verdict: null,          // yalnızca demo: son kapanan segmentin kararı (bitişte demo sonucu)
  profile: null,          // hesabın profil ilerlemesi (son segmentin ya da finish'in cevabı; iki modda da)
  challenge: null,        // SMS ekranının ilk kodu
  stepUpThen: null,       // SMS doğrulanınca gidilecek ekran
  risk: null,             // yalnızca demo: GET …/risk cevabı (gösterge ve karar paneli)
  notice: null,
  error: null,
};

function App() {
  const t = useText(TEXT);
  const { lang } = useLang();
  const [state, setState] = useState(INITIAL);
  const [busy, setBusy] = useState(false);
  // Çıkışta artar: önceki oturumdan hâlâ süren istekler sonuçlandığında state'e yazmasın
  const runRef = useRef(0);

  const update = (patch) => setState((s) => ({ ...s, ...patch }));

  // Sekme kapanışı ya da yenileme: açık segment ve oturum ABANDONED olsun. Tamamlanmış oturumda
  // sunucu bunu yok sayar.
  const { bankSessionId: openBankSessionId } = state;
  useEffect(() => {
    if (!openBankSessionId) return undefined;
    const handlePageHide = () => {
      bankApi.endBankSession(openBankSessionId).catch((err) => console.warn('[App] oturum kapatılamadı', err));
    };
    window.addEventListener('pagehide', handlePageHide);
    return () => window.removeEventListener('pagehide', handlePageHide);
  }, [openBankSessionId]);

  // Segmentler effect'te değil, olay fonksiyonlarında açılır: StrictMode effect'leri iki kez
  // çalıştırır, bu da aynı segmenti iki kez açmaya çalışırdı.
  async function run(task) {
    const id = runRef.current;
    const isCurrent = () => id === runRef.current;
    setBusy(true);
    try {
      await task(isCurrent);
    } catch (err) {
      if (isCurrent()) update({ error: errorMessage(err, lang) });
    } finally {
      if (isCurrent()) setBusy(false);
    }
  }

  // Demo göstergesini sunucudaki son kararla yeniler. Gösterge akışı kesmez: okunamazsa eski değer
  // güncelmiş gibi durmasın diye boşaltılır.
  async function refreshRisk(bankSessionId, isCurrent) {
    if (MODE !== Mode.DEMO) return;
    let risk = null;
    try {
      risk = await bankApi.getRisk(bankSessionId);
    } catch (err) {
      console.warn('[App] risk okunamadı', err);
    }
    if (isCurrent()) update({ risk });
  }

  // Segment kapandı: demo kararını sakla, test listesine (ya da SMS'e) geç
  async function afterSegment(assessment, session, isCurrent) {
    const { bankSessionId, tests, stepUpEnabled, completedTests } = session;
    await refreshRisk(bankSessionId, isCurrent);
    if (!isCurrent()) return;
    const verdict = MODE === Mode.DEMO ? assessment.action ?? null : null;
    const profile = assessment.profile ?? null;
    const finished = nextTest(tests, completedTests) === null;
    const route = routeAfterSegment(assessment.action, { mode: MODE, stepUpEnabled, finished });
    if (route.screen === Screen.STEP_UP) {
      const challenge = await bankApi.startStepUp(bankSessionId);
      if (!isCurrent()) return;
      update({ ...session, verdict, profile, screen: Screen.STEP_UP, segmentSessionId: null, segmentContent: null, segmentLanguage: null, challenge, stepUpThen: route.then });
      return;
    }
    update({
      ...session, verdict, profile, screen: route.screen, segmentSessionId: null, segmentContent: null, segmentLanguage: null,
      challenge: null, stepUpThen: null,
    });
  }

  function handleConsent({ actorCode, consentGiven, skipStroop = false }) {
    update({ actorCode, consentGiven, skipStroop: Boolean(skipStroop), screen: Screen.LOGIN, notice: null });
  }

  function handleRegistered(username) {
    update({
      screen: Screen.LOGIN,
      notice: `Hesabınız oluşturuldu. Şimdi ${username} kullanıcı adı ve şifrenizle giriş yapın.`,
    });
  }

  // Giriş başarılı: LOGIN segmentini kapat, test listesine geç. Olaylar segment kapanmadan gönderilir;
  // gönderilemezse hata ekranı çıkar ve oturum bırakılır, böylece eksik veri profile girmez.
  function handleLoggedIn(result, username, events) {
    // Test listesi olmayan cevap eski bir backend'den gelir: boş batarya sanılıp oturum açık kalmasın
    if (!Array.isArray(result.tests)) {
      update({ bankSessionId: result.bankSessionId, error: t.incompatible });
      return undefined;
    }
    return run(async (isCurrent) => {
      const session = {
        username,
        bankSessionId: result.bankSessionId,
        tests: result.tests,
        stepUpEnabled: Boolean(result.stepUpEnabled),
        completedTests: 0,
      };
      update({ ...session, notice: null });
      await sendBufferedEvents(result.loginSegment.sessionId, events, bankApi.syncEvents);
      if (!isCurrent()) return;
      const assessment = await bankApi.completeSegment(result.bankSessionId, result.loginSegment.sessionId);
      if (!isCurrent()) return;
      await afterSegment(assessment, session, isCurrent);
    });
  }

  // Sıradaki testin segmentini açar ve bileşenini gösterir. Bileşeni olmayan test açılmaz: yarım
  // segment kalmasın.
  function handleStartTest() {
    const { bankSessionId, tests, completedTests } = state;
    const test = nextTest(tests, completedTests);
    if (!TEST_COMPONENTS[test]) {
      update({ error: t.noUi(segmentLabel(test, lang)) });
      return undefined;
    }
    return run(async (isCurrent) => {
      const { sessionId, content, language, seenBefore } = await bankApi.startSegment(bankSessionId, test);
      if (!isCurrent()) return;
      // Fare testleri olaylarını kendileri kaydeder; Logger'ın sıra numaraları onlarınkiyle çakışmasın
      if (!RECORDS_OWN_EVENTS.has(test)) Logger.getInstance().startSession(sessionId, bankApi.syncEvents);
      update({ screen: Screen.TEST, segmentSessionId: sessionId, segmentContent: content ?? null,
        segmentLanguage: language ?? null, segmentSeenBefore: seenBefore === true });
    });
  }

  // recording: fare testlerinde { task, events } (kendi kayıtları); diğer testlerde yok, olaylar Logger'da.
  // Olaylar segment kapanmadan gönderilir; gönderilemezse hata ekranı çıkar, segment kapanmaz.
  function handleTestComplete(recording) {
    const { bankSessionId, segmentSessionId, tests, stepUpEnabled, completedTests } = state;
    const test = nextTest(tests, completedTests);
    return run(async (isCurrent) => {
      if (RECORDS_OWN_EVENTS.has(test)) {
        await sendBufferedEvents(segmentSessionId, toLogEvents(recording?.events ?? []), bankApi.syncEvents);
      } else {
        await Logger.getInstance().endSession();
      }
      if (!isCurrent()) return;
      const assessment = await bankApi.completeSegment(bankSessionId, segmentSessionId);
      if (!isCurrent()) return;
      await afterSegment(assessment,
        { bankSessionId, tests, stepUpEnabled, completedTests: completedTests + 1 }, isCurrent);
    });
  }

  function handleStepUpVerified() {
    const { bankSessionId, stepUpThen } = state;
    return run(async (isCurrent) => {
      await refreshRisk(bankSessionId, isCurrent);
      if (!isCurrent()) return;
      update({ screen: stepUpThen, challenge: null, stepUpThen: null });
    });
  }

  // "Bitir": oturumun bittiğini sunucuya bildir (oturum COMPLETED), sonra bitiş ekranı
  function handleFinish() {
    const { bankSessionId } = state;
    return run(async (isCurrent) => {
      const result = await bankApi.finishSession(bankSessionId);
      if (!isCurrent()) return;
      // Eski backend profile döndürmez: son segmentin cevabındaki kalır
      setState((s) => ({ ...s, screen: Screen.DONE, profile: result?.profile ?? s.profile }));
    });
  }

  // SMS denemeleri bitti: sunucu oturumu durdurdu; demo sonucu "Reddedildi"
  function handleStepUpBlocked() {
    const { bankSessionId } = state;
    update({ screen: Screen.DONE, verdict: 'BLOCK', challenge: null, stepUpThen: null });
    return run((isCurrent) => refreshRisk(bankSessionId, isCurrent));
  }

  // Çıkış, "Değiştir", "Yeni oturum" ve hata sonrası: oturumu kapat (arka planda), başa dön
  function handleReset() {
    const { bankSessionId } = state;
    // Önce olaylar: /end'den sonra segment kapalıdır, /logs/sync 409 döner
    const flushed = Logger.getInstance().endSession()
      .catch((err) => console.warn('[App] olaylar gönderilemedi', err));
    if (bankSessionId) {
      flushed.then(() => bankApi.endBankSession(bankSessionId)).catch((err) => console.warn('[App] oturum kapatılamadı', err));
    }
    runRef.current += 1;
    setBusy(false);
    setState(INITIAL);
  }

  const next = nextTest(state.tests, state.completedTests);

  let content;
  if (state.error) {
    content = (
      <section className="panel" role="alert" aria-labelledby="error-title">
        <header className="panel-head">
          <h2 id="error-title">{t.errorTitle}</h2>
        </header>
        <p className="callout callout-danger">{state.error}</p>
        <div className="panel-actions">
          <button type="button" className="btn btn-primary btn-lg" onClick={handleReset}>{t.back}</button>
        </div>
      </section>
    );
  } else {
    switch (state.screen) {
      case Screen.WELCOME:
        content = <WelcomePage onStart={() => update({ screen: Screen.CONSENT })} />;
        break;
      case Screen.CONSENT:
        content = <ConsentPage onAccept={handleConsent} />;
        break;
      case Screen.REGISTER:
        content = (
          <RegisterPage
            actorCode={state.actorCode}
            consentGiven={state.consentGiven}
            onRegistered={handleRegistered}
            onShowLogin={() => update({ screen: Screen.LOGIN, notice: null })}
          />
        );
        break;
      case Screen.LOGIN:
        content = (
          <LoginPage
            actorCode={state.actorCode}
            consentGiven={state.consentGiven}
            skipStroop={state.skipStroop}
            mode={MODE}
            notice={state.notice}
            onLoggedIn={handleLoggedIn}
            onShowRegister={() => update({ screen: Screen.REGISTER, notice: null })}
          />
        );
        break;
      case Screen.TESTS:
        content = (
          <TestListPage
            tests={state.tests}
            completedCount={state.completedTests}
            next={next}
            busy={busy}
            onStart={handleStartTest}
            onFinish={handleFinish}
          />
        );
        break;
      case Screen.TEST: {
        const Test = TEST_COMPONENTS[next];
        content = Test ? (
          <Test content={state.segmentContent} language={state.segmentLanguage} seenBefore={state.segmentSeenBefore}
            index={state.completedTests + 1} total={state.tests.length}
            busy={busy} onComplete={handleTestComplete} />
        ) : null;
        break;
      }
      case Screen.STEP_UP:
        content = (
          <StepUpPage
            bankSessionId={state.bankSessionId}
            challenge={state.challenge}
            onVerified={handleStepUpVerified}
            onBlocked={handleStepUpBlocked}
          />
        );
        break;
      case Screen.DONE:
        content = (
          <DonePage
            verdict={MODE === Mode.DEMO ? state.verdict : null}
            reasons={state.risk?.reasons}
            segments={MODE === Mode.DEMO ? state.risk?.segments : undefined}
            completed={state.tests.slice(0, state.completedTests)}
            actorCode={state.actorCode}
            profile={state.profile}
            onRestart={handleReset}
          />
        );
        break;
      default:
        content = null;
    }
  }

  const signedIn = [Screen.TESTS, Screen.TEST, Screen.STEP_UP].includes(state.screen);

  return (
    <div className="app">
      <AppHeader
        mode={MODE}
        actorCode={state.actorCode}
        signedIn={signedIn && !state.error}
        risk={state.risk}
        onChangeParticipant={handleReset}
        onLogout={handleReset}
      />
      <main className="app-main">{content}</main>
    </div>
  );
}

export default App;
