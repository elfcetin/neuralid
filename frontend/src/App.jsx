import { useEffect, useRef, useState } from 'react';
import { sendBufferedEvents } from './logging/EventBuffer';
import { Logger } from './logging/Logger';
import * as bankApi from './services/bankApi';
import { errorMessage } from './bank/errors';
import { Mode, Screen, modeFromSearch, routeAfterSegment, routeAfterTransfer, segmentForScreen } from './bank/flow';
import BankHeader from './bank/ui/BankHeader';
import BlockedPage from './bank/ui/BlockedPage';
import ConsentPage from './bank/ui/ConsentPage';
import DashboardPage from './bank/ui/DashboardPage';
import DonePage from './bank/ui/DonePage';
import LoginPage from './bank/ui/LoginPage';
import RegisterPage from './bank/ui/RegisterPage';
import StepUpPage from './bank/ui/StepUpPage';
import TransferPage from './bank/ui/TransferPage';
import './bank/bank.css';

// ?demo=1: risk göstergesi ve kararlar (SMS, durdurma) açık. Yoksa veri toplama modu: kararlar
// yalnızca sunucuda kaydedilir, akış hiç kesilmez. Sayfa yüklenirken bir kez okunur.
const MODE = modeFromSearch(window.location.search);

const INITIAL = {
  screen: Screen.CONSENT,
  actorCode: null,        // klavyedeki kişinin kendi kodu (onay ekranı)
  consentGiven: false,    // onay ekranındaki açık onay; kayıt ve giriş isteğiyle gider
  username: null,         // giriş yapılan hesap (hesap sahibinin kodu)
  bankSessionId: null,
  segmentSessionId: null, // açık DASHBOARD/TRANSFER segmenti
  challenge: null,        // SMS ekranının ilk kodu
  transferDescription: null, // talimat kartındaki sabit açıklama (sunucudan)
  stepUpThen: null,       // SMS doğrulanınca gidilecek ekran
  risk: null,             // yalnızca demo: GET …/risk cevabı (gösterge ve karar paneli)
  wrongCodes: false,      // oturum SMS denemeleri bittiği için durduruldu
  notice: null,
  error: null,
};

function App() {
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
      if (isCurrent()) update({ error: errorMessage(err) });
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

  // Ekrana geçer; DASHBOARD/TRANSFER ise önce segmentini açar
  async function enter(screen, bankSessionId, isCurrent) {
    const segment = segmentForScreen(screen);
    let segmentSessionId = null;
    const patch = {};
    if (screen === Screen.TRANSFER) {
      // Segment açılmadan önce: metin alınamazsa yarım segment kalmasın
      const instructions = await bankApi.getInstructions();
      if (!isCurrent()) return;
      patch.transferDescription = instructions.transfer.description;
    }
    if (segment) {
      ({ sessionId: segmentSessionId } = await bankApi.startSegment(bankSessionId, segment));
      if (!isCurrent()) return;
      Logger.getInstance().startSession(segmentSessionId, bankApi.syncEvents);
    }
    update({ ...patch, screen, segmentSessionId, challenge: null, stepUpThen: null });
  }

  async function follow(route, bankSessionId, isCurrent) {
    if (route.screen === Screen.STEP_UP) {
      const challenge = await bankApi.startStepUp(bankSessionId);
      if (!isCurrent()) return;
      update({ screen: Screen.STEP_UP, segmentSessionId: null, challenge, stepUpThen: route.then });
      return;
    }
    await enter(route.screen, bankSessionId, isCurrent);
  }

  function handleConsent({ actorCode, consentGiven }) {
    update({ actorCode, consentGiven, screen: Screen.LOGIN, notice: null });
  }

  function handleRegistered(username) {
    update({
      screen: Screen.LOGIN,
      notice: `Hesabınız oluşturuldu. Şimdi ${username} kullanıcı adı ve şifrenizle giriş yapın.`,
    });
  }

  // Giriş başarılı: LOGIN segmentini kapat, karara göre ana sayfaya ya da SMS'e geç
  // Olaylar segment kapanmadan gönderilir; gönderilemezse hata ekranı çıkar ve oturum bırakılır,
  // böylece eksik veri profile girmez.
  function handleLoggedIn(result, username, events) {
    return run(async (isCurrent) => {
      update({ username, bankSessionId: result.bankSessionId, notice: null });
      await sendBufferedEvents(result.loginSegment.sessionId, events, bankApi.syncEvents);
      if (!isCurrent()) return;
      const assessment = await bankApi.completeSegment(result.bankSessionId, result.loginSegment.sessionId);
      await refreshRisk(result.bankSessionId, isCurrent);
      if (!isCurrent()) return;
      await follow(routeAfterSegment('LOGIN', assessment.action, MODE), result.bankSessionId, isCurrent);
    });
  }

  function handleGoToTransfer() {
    const { bankSessionId, segmentSessionId } = state;
    return run(async (isCurrent) => {
      await Logger.getInstance().endSession();
      if (!isCurrent()) return;
      const assessment = await bankApi.completeSegment(bankSessionId, segmentSessionId);
      await refreshRisk(bankSessionId, isCurrent);
      if (!isCurrent()) return;
      await follow(routeAfterSegment('DASHBOARD', assessment.action, MODE), bankSessionId, isCurrent);
    });
  }

  function handleSubmitTransfer() {
    const { bankSessionId, segmentSessionId } = state;
    return run(async (isCurrent) => {
      await Logger.getInstance().endSession();
      if (!isCurrent()) return;
      const result = await bankApi.submitTransfer(bankSessionId, { sessionId: segmentSessionId });
      await refreshRisk(bankSessionId, isCurrent);
      if (!isCurrent()) return;
      await follow(routeAfterTransfer(result.transferStatus, MODE), bankSessionId, isCurrent);
    });
  }

  function handleStepUpVerified() {
    const { bankSessionId, stepUpThen } = state;
    return run(async (isCurrent) => {
      await refreshRisk(bankSessionId, isCurrent);
      if (!isCurrent()) return;
      await enter(stepUpThen, bankSessionId, isCurrent);
    });
  }

  function handleStepUpBlocked() {
    const { bankSessionId } = state;
    update({ screen: Screen.BLOCKED, wrongCodes: true, challenge: null, stepUpThen: null });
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

  let content;
  if (state.error) {
    content = (
      <section className="bank-panel" role="alert">
        <h2>Bir sorun oluştu</h2>
        <p className="form-error">{state.error}</p>
        <button type="button" className="btn-primary" onClick={handleReset}>Başa dön</button>
      </section>
    );
  } else {
    switch (state.screen) {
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
            mode={MODE}
            notice={state.notice}
            onLoggedIn={handleLoggedIn}
            onShowRegister={() => update({ screen: Screen.REGISTER, notice: null })}
          />
        );
        break;
      case Screen.DASHBOARD:
        content = (
          <DashboardPage username={state.username} busy={busy} onTransfer={handleGoToTransfer} onLogout={handleReset} />
        );
        break;
      case Screen.TRANSFER:
        content = (
          <TransferPage description={state.transferDescription} busy={busy} onSubmit={handleSubmitTransfer} />
        );
        break;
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
      case Screen.BLOCKED:
        content = <BlockedPage risk={state.risk} wrongCodes={state.wrongCodes} onExit={handleReset} />;
        break;
      case Screen.DONE:
        content = <DonePage onRestart={handleReset} />;
        break;
      default:
        content = null;
    }
  }

  const signedIn = [Screen.DASHBOARD, Screen.TRANSFER, Screen.STEP_UP].includes(state.screen);

  return (
    <div className="bank-app">
      <BankHeader
        mode={MODE}
        actorCode={state.actorCode}
        signedIn={signedIn && !state.error}
        risk={state.risk}
        onChangeParticipant={handleReset}
        onLogout={handleReset}
      />
      <main className="bank-main">{content}</main>
      <footer className="bank-footer">
        NeuralBank kurgusal bir bankadır. Gerçek para, hesap veya kart kullanılmaz.
      </footer>
    </div>
  );
}

export default App;
