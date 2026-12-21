import { useState } from 'react';
import { EventBuffer } from '../../logging/EventBuffer';
import { useEventCapture } from '../../logging/useEventCapture';
import * as bankApi from '../../services/bankApi';
import { normalizeParticipantCode } from '../../services/participantId';
import { errorMessage } from '../errors';
import TextField from './TextField';

// LOGIN segmenti. Kullanıcı adı ön doldurulmaz: yazılışı da davranış verisinin parçası.
// Segment ancak giriş başarılı olunca açıldığı için olaylar tamponda birikir ve onLoggedIn'e verilir.
// onLoggedIn(result, username, events) bitene kadar düğme meşgul kalır (App segmenti kapatıp yönlendirir).
function LoginPage({ actorCode, consentGiven, skipStroop = false, mode, notice, onLoggedIn, onShowRegister }) {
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
      setError('Kullanıcı adı ve şifrenizi yazın.');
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
      setError(errorMessage(err));
      if (err.code === 'INVALID_CREDENTIALS') restart();
      setBusy(false);
      return;
    }
    await onLoggedIn(result, name, events);
  }

  return (
    <form ref={areaRef} className="panel" onSubmit={handleSubmit} noValidate aria-labelledby="login-title">
      <header className="panel-head">
        <p className="eyebrow">Adım 2 · Giriş</p>
        <h2 id="login-title">Giriş</h2>
        <p className="panel-lead">Hesabın kullanıcı adı ve şifresiyle giriş yapın.</p>
      </header>
      {notice && <p className="callout callout-info notice" role="status">{notice}</p>}
      <TextField
        id="username"
        label="Kullanıcı adı"
        value={username}
        onChange={(e) => setUsername(e.target.value)}
        maxLength={40}
        autoCapitalize="characters"
      />
      <TextField
        id="password"
        label="Şifre"
        type="password"
        autoComplete="new-password"
        value={password}
        onChange={(e) => setPassword(e.target.value)}
        maxLength={64}
      />
      {error && <p className="form-error" role="alert">{error}</p>}
      <button type="submit" className="btn btn-primary btn-lg btn-block" disabled={busy}>
        {busy ? 'Giriş yapılıyor…' : 'Giriş yap'}
      </button>
      <p className="panel-switch">
        İlk kez mi giriyorsunuz?{' '}
        <button type="button" className="btn-link" onClick={onShowRegister}>Hesap oluşturun</button>
      </p>
    </form>
  );
}

export default LoginPage;
