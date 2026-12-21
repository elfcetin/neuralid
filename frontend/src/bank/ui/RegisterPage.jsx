import { useState } from 'react';
import * as bankApi from '../../services/bankApi';
import { isValidParticipantCode, normalizeParticipantCode } from '../../services/participantId';
import { errorMessage } from '../errors';
import { MAX_PASSWORD, PASSWORD_HINT, passwordChecks, passwordError } from '../password';
import { CheckIcon, DotIcon } from '../../ui/icons';
import TextField from './TextField';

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
    const invalidPassword = passwordError(password);
    if (invalidPassword) next.password = invalidPassword;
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
    <form className="panel" onSubmit={handleSubmit} noValidate aria-labelledby="register-title">
      <header className="panel-head">
        <p className="eyebrow">Adım 2 · Kayıt</p>
        <h2 id="register-title">Hesap oluştur</h2>
        <p className="panel-lead">
          İlk kez katılıyorsanız bir demo hesabı oluşturun. Kullanıcı adınız, kendi
          katılımcı kodunuzdur{actorCode ? <>: <strong className="mono">{actorCode}</strong></> : null}. Şifrenizi
          de not alın; sonraki oturumlarda aynı kod ve şifreyle gireceksiniz.
        </p>
      </header>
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
        hint={PASSWORD_HINT}
        details={<PasswordRules password={password} />}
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
      <button type="submit" className="btn btn-primary btn-lg btn-block" disabled={busy}>
        {busy ? 'Oluşturuluyor…' : 'Hesabı oluştur'}
      </button>
      <p className="panel-switch">
        Hesabınız var mı?{' '}
        <button type="button" className="btn-link" onClick={onShowLogin}>Giriş yapın</button>
      </p>
    </form>
  );
}

// Şifre kuralları, yazdıkça işaretlenir. Kayıt ekranı bir segment değil: anlık geri bildirim ölçümü etkilemez.
function PasswordRules({ password }) {
  return (
    <ul className="password-rules" aria-label="Şifre kuralları">
      {passwordChecks(password).map((check) => (
        <li key={check.key} className={check.ok ? 'is-met' : undefined}>
          <span className="password-rule-icon" aria-hidden="true">
            {check.ok ? <CheckIcon size={14} strokeWidth={2.4} /> : <DotIcon size={14} />}
          </span>
          {check.label}
          <span className="visually-hidden">{check.ok ? ' (sağlandı)' : ' (henüz değil)'}</span>
        </li>
      ))}
    </ul>
  );
}

export default RegisterPage;
