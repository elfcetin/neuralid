import { useState } from 'react';
import { useLang, useText } from '../../i18n/language';
import { EventBuffer } from '../../logging/EventBuffer';
import { useEventCapture } from '../../logging/useEventCapture';
import * as bankApi from '../../services/bankApi';
import { normalizeParticipantCode } from '../../services/participantId';
import { errorMessage } from '../errors';
import TextField from './TextField';

// LOGIN segmenti. Kullanıcı adı ön doldurulmaz: yazılışı da davranış verisinin parçası.
// Segment ancak giriş başarılı olunca açıldığı için olaylar tamponda birikir ve onLoggedIn'e verilir.
// onLoggedIn(result, username, events) bitene kadar düğme meşgul kalır (App segmenti kapatıp yönlendirir).
const TEXT = {
  tr: {
    eyebrow: 'Adım 2 · Giriş', title: 'Giriş', lead: 'Hesabın kullanıcı adı ve şifresiyle giriş yapın.',
    username: 'Kullanıcı adı', password: 'Şifre', missing: 'Kullanıcı adı ve şifrenizi yazın.',
    busy: 'Giriş yapılıyor…', submit: 'Giriş yap', first: 'İlk kez mi giriyorsunuz?', create: 'Hesap oluşturun',
  },
  en: {
    eyebrow: 'Step 2 · Sign in', title: 'Sign in', lead: 'Sign in with the account’s username and password.',
    username: 'Username', password: 'Password', missing: 'Enter your username and password.',
    busy: 'Signing in…', submit: 'Sign in', first: 'First time here?', create: 'Create an account',
  },
};

function LoginPage({ actorCode, consentGiven, skipStroop = false, mode, notice, onLoggedIn, onShowRegister }) {
  const t = useText(TEXT);
  const { lang } = useLang();
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const [buffer] = useState(() => new EventBuffer());
  const areaRef = useEventCapture(buffer);

  // Hatalı giriş: deneme baştan yazılır. Yalnızca şifre temizlenseydi tampon kullanıcı adı olmadan
  // dolar, o alanın özellikleri 0 olup profili bozardı. Odak yeniden verilir ki FOCUS işareti oluşsun.
  function restart() {
    setUsername('');
    setPassword('');
    document.activeElement?.blur?.();
    buffer.clear();
    document.getElementById('username')?.focus();
  }

  async function handleSubmit(e) {
    e.preventDefault();
    if (!username.trim() || !password) {
      setError(t.missing);
      return;
    }
    setError(null);
    setBusy(true);
    const name = normalizeParticipantCode(username);
    const events = buffer.snapshot(); // gönderme anına kadar olanlar
    let result;
    try {
      result = await bankApi.login({ username: name, password, actorCode, consentGiven, mode, skipStroop });
    } catch (err) {
      setError(errorMessage(err, lang));
      if (err.code === 'INVALID_CREDENTIALS') restart();
      setBusy(false);
      return;
    }
    await onLoggedIn(result, name, events);
  }

  return (
    <form ref={areaRef} className="panel" onSubmit={handleSubmit} noValidate aria-labelledby="login-title">
      <header className="panel-head">
        <p className="eyebrow">{t.eyebrow}</p>
        <h2 id="login-title">{t.title}</h2>
        <p className="panel-lead">{t.lead}</p>
      </header>
      {notice && <p className="callout callout-info notice" role="status">{notice}</p>}
      <TextField
        id="username"
        label={t.username}
        value={username}
        onChange={(e) => setUsername(e.target.value)}
        maxLength={40}
        autoCapitalize="characters"
      />
      <TextField
        id="password"
        label={t.password}
        type="password"
        autoComplete="new-password"
        value={password}
        onChange={(e) => setPassword(e.target.value)}
        maxLength={64}
      />
      {error && <p className="form-error" role="alert">{error}</p>}
      <button type="submit" className="btn btn-primary btn-lg btn-block" disabled={busy}>
        {busy ? t.busy : t.submit}
      </button>
      <p className="panel-switch">
        {t.first}{' '}
        <button type="button" className="btn-link" onClick={onShowRegister}>{t.create}</button>
      </p>
    </form>
  );
}

export default LoginPage;
