import { useState } from 'react';
import { useLang, useText } from '../../i18n/language';
import * as bankApi from '../../services/bankApi';
import { ApiError } from '../../services/apiClient';
import { errorMessage } from '../errors';
import TextField from './TextField';

// Simüle SMS doğrulaması (yalnızca demo modu ve sunucuda neuralbank.step-up.enabled=true iken; şimdilik
// kapalı, ekran kullanılmıyor ama silinmedi). İlk kodu App, bu ekrana geçmeden ister: ekranın
// kendisi açılışta istek atmaz (StrictMode'da effect iki kez çalışıp iki kod üretirdi).
const TEXT = {
  tr: {
    sixDigits: '6 haneli kodu yazın.', eyebrow: 'Ek doğrulama', title: 'Güvenlik doğrulaması',
    lead: 'Devam etmek için kayıtlı telefonunuza gönderilen 6 haneli kodu girin.',
    smsLabel: 'Simüle SMS', smsMeta: 'Simüle SMS · gerçek mesaj gönderilmez',
    smsBody: (code) => <>NeuralID: Doğrulama kodunuz <strong className="mono">{code}</strong>. Bu kodu kimseyle paylaşmayın.</>,
    codeLabel: 'Doğrulama kodu', busy: 'Doğrulanıyor…', submit: 'Doğrula', noCode: 'Kod gelmedi mi?', resend: 'Yeni kod gönder',
  },
  en: {
    sixDigits: 'Enter the 6-digit code.', eyebrow: 'Extra verification', title: 'Security check',
    lead: 'To continue, enter the 6-digit code sent to your registered phone.',
    smsLabel: 'Simulated SMS', smsMeta: 'Simulated SMS · no real message is sent',
    smsBody: (code) => <>NeuralID: Your verification code is <strong className="mono">{code}</strong>. Do not share it with anyone.</>,
    codeLabel: 'Verification code', busy: 'Verifying…', submit: 'Verify', noCode: 'Didn’t get a code?', resend: 'Send a new code',
  },
};

function StepUpPage({ bankSessionId, challenge: initialChallenge, onVerified, onBlocked }) {
  const t = useText(TEXT);
  const { lang } = useLang();
  const [challenge, setChallenge] = useState(initialChallenge);
  const [code, setCode] = useState('');
  const [error, setError] = useState(null);
  const [expired, setExpired] = useState(false);
  const [busy, setBusy] = useState(false);

  async function handleSubmit(e) {
    e.preventDefault();
    if (!/^\d{6}$/.test(code)) {
      setError(t.sixDigits);
      return;
    }
    setError(null);
    setBusy(true);
    try {
      const result = await bankApi.verifyStepUp(bankSessionId, { challengeId: challenge.challengeId, code });
      await onVerified(result);
    } catch (err) {
      if (err instanceof ApiError && err.code === 'TOO_MANY_ATTEMPTS') {
        onBlocked();
        return;
      }
      setExpired(err instanceof ApiError && err.code === 'CHALLENGE_EXPIRED');
      setError(errorMessage(err, lang));
      setCode('');
      setBusy(false);
    }
  }

  async function handleResend() {
    setBusy(true);
    try {
      setChallenge(await bankApi.startStepUp(bankSessionId));
      setExpired(false);
      setError(null);
      setCode('');
    } catch (err) {
      setError(errorMessage(err, lang));
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className="panel" onSubmit={handleSubmit} noValidate aria-labelledby="step-up-title">
      <header className="panel-head">
        <p className="eyebrow">{t.eyebrow}</p>
        <h2 id="step-up-title">{t.title}</h2>
        <p className="panel-lead">{t.lead}</p>
      </header>

      <div className="sms-preview" aria-label={t.smsLabel}>
        <p className="sms-meta">{t.smsMeta}</p>
        <p className="sms-body">{t.smsBody(challenge.simulatedCode)}</p>
      </div>

      <TextField
        id="sms-code"
        label={t.codeLabel}
        inputMode="numeric"
        maxLength={6}
        className="text-input mono code-input"
        value={code}
        onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))}
      />
      {error && <p className="form-error" role="alert">{error}</p>}
      <button type="submit" className="btn btn-primary btn-lg btn-block" disabled={busy || expired}>
        {busy ? t.busy : t.submit}
      </button>
      <p className="panel-switch">
        {t.noCode}{' '}
        <button type="button" className="btn-link" onClick={handleResend} disabled={busy}>{t.resend}</button>
      </p>
    </form>
  );
}

export default StepUpPage;
