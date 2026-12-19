import { useState } from 'react';
import * as bankApi from '../../services/bankApi';
import { ApiError } from '../../services/apiClient';
import { errorMessage } from '../errors';
import TextField from './TextField';

// Simüle SMS doğrulaması (yalnızca demo modu ve sunucuda neuralbank.step-up.enabled=true iken; şimdilik
// kapalı, ekran kullanılmıyor ama silinmedi). İlk kodu App, bu ekrana geçmeden ister: ekranın
// kendisi açılışta istek atmaz (StrictMode'da effect iki kez çalışıp iki kod üretirdi).
function StepUpPage({ bankSessionId, challenge: initialChallenge, onVerified, onBlocked }) {
  const [challenge, setChallenge] = useState(initialChallenge);
  const [code, setCode] = useState('');
  const [error, setError] = useState(null);
  const [expired, setExpired] = useState(false);
  const [busy, setBusy] = useState(false);

  async function handleSubmit(e) {
    e.preventDefault();
    if (!/^\d{6}$/.test(code)) {
      setError('6 haneli kodu yazın.');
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
      setError(errorMessage(err));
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
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className="panel" onSubmit={handleSubmit} noValidate aria-labelledby="step-up-title">
      <header className="panel-head">
        <p className="eyebrow">Ek doğrulama</p>
        <h2 id="step-up-title">Güvenlik doğrulaması</h2>
        <p className="panel-lead">
          Devam etmek için kayıtlı telefonunuza gönderilen 6 haneli kodu girin.
        </p>
      </header>

      <div className="sms-preview" aria-label="Simüle SMS">
        <p className="sms-meta">Simüle SMS · gerçek mesaj gönderilmez</p>
        <p className="sms-body">
          NeuralID: Doğrulama kodunuz <strong className="mono">{challenge.simulatedCode}</strong>.
          Bu kodu kimseyle paylaşmayın.
        </p>
      </div>

      <TextField
        id="sms-code"
        label="Doğrulama kodu"
        inputMode="numeric"
        maxLength={6}
        className="text-input mono code-input"
        value={code}
        onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))}
      />
      {error && <p className="form-error" role="alert">{error}</p>}
      <button type="submit" className="btn btn-primary btn-lg btn-block" disabled={busy || expired}>
        {busy ? 'Doğrulanıyor…' : 'Doğrula'}
      </button>
      <p className="panel-switch">
        Kod gelmedi mi?{' '}
        <button type="button" className="btn-link" onClick={handleResend} disabled={busy}>Yeni kod gönder</button>
      </p>
    </form>
  );
}

export default StepUpPage;
