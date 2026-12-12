import { useState } from 'react';
import * as bankApi from '../../services/bankApi';
import { isValidParticipantCode, normalizeParticipantCode } from '../../services/participantId';
import { errorMessage } from '../errors';
import TextField from './TextField';

const MIN_PASSWORD = 6;
const MAX_PASSWORD = 64;

// İlk giriş: kullanıcı adı (= kendi katılımcı kodu) ve demo şifresi (iki kez).
// Kayıt ekranı bir segment değil; davranışı kaydedilmez.
function RegisterPage({ actorCode, consentGiven, onRegistered, onShowLogin }) {
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [repeat, setRepeat] = useState('');
  const [errors, setErrors] = useState({});
  const [formError, setFormError] = useState(null);
  const [busy, setBusy] = useState(false);

  function validate() {
    const next = {};
    if (!isValidParticipantCode(username)) next.username = 'Kullanıcı adınız katılımcı kodunuzdur (ör. P07).';
    if (password.length < MIN_PASSWORD || password.length > MAX_PASSWORD) {
      next.password = `Şifre ${MIN_PASSWORD}–${MAX_PASSWORD} karakter olmalı.`;
    }
    if (repeat !== password) next.repeat = 'Şifreler aynı değil.';
    return next;
  }

  async function handleSubmit(e) {
    e.preventDefault();
    const next = validate();
    setErrors(next);
    setFormError(null);
    if (Object.keys(next).length > 0) return;
    setBusy(true);
    try {
      const result = await bankApi.register({
        username: normalizeParticipantCode(username),
        password,
        actorCode,
        consentGiven,
      });
      onRegistered(result.username);
    } catch (err) {
      setFormError(errorMessage(err));
      setBusy(false);
    }
  }

  return (
    <form className="bank-panel" onSubmit={handleSubmit} noValidate>
      <h2>Hesap oluştur</h2>
      <p className="panel-lead">
        NeuralBank'i ilk kez kullanıyorsanız bir demo hesabı oluşturun. Kullanıcı adınız, kendi
        katılımcı kodunuzdur.
      </p>
      <TextField
        id="username"
        label="Kullanıcı adı"
        value={username}
        onChange={(e) => setUsername(e.target.value)}
        maxLength={40}
        autoCapitalize="characters"
        error={errors.username}
      />
      <TextField
        id="password"
        label="Demo şifresi"
        type="password"
        autoComplete="new-password"
        value={password}
        onChange={(e) => setPassword(e.target.value)}
        maxLength={MAX_PASSWORD}
        hint="Gerçek bir şifrenizi kullanmayın."
        error={errors.password}
      />
      <TextField
        id="password-repeat"
        label="Demo şifresi (tekrar)"
        type="password"
        autoComplete="new-password"
        value={repeat}
        onChange={(e) => setRepeat(e.target.value)}
        maxLength={MAX_PASSWORD}
        error={errors.repeat}
      />
      {formError && <p className="form-error" role="alert">{formError}</p>}
      <button type="submit" className="btn-primary btn-block" disabled={busy}>
        {busy ? 'Oluşturuluyor…' : 'Hesabı oluştur'}
      </button>
      <p className="panel-switch">
        Hesabınız var mı?{' '}
        <button type="button" className="btn-link" onClick={onShowLogin}>Giriş yapın</button>
      </p>
    </form>
  );
}

export default RegisterPage;
