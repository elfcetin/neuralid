import { useState } from 'react';
import * as bankApi from '../../services/bankApi';
import { normalizeParticipantCode } from '../../services/participantId';
import { errorMessage } from '../errors';
import TextField from './TextField';

// LOGIN segmenti. Kullanıcı adı ön doldurulmaz: yazılışı da davranış verisinin parçası.
// onLoggedIn(result, username) bitene kadar düğme meşgul kalır (App segmenti kapatıp yönlendirir).
function LoginPage({ actorCode, mode, notice, onLoggedIn, onShowRegister }) {
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  async function handleSubmit(e) {
    e.preventDefault();
    if (!username.trim() || !password) {
      setError('Kullanıcı adı ve şifrenizi yazın.');
      return;
    }
    setError(null);
    setBusy(true);
    const name = normalizeParticipantCode(username);
    let result;
    try {
      result = await bankApi.login({ username: name, password, actorCode, mode });
    } catch (err) {
      setError(errorMessage(err));
      setPassword('');
      setBusy(false);
      return;
    }
    await onLoggedIn(result, name);
  }

  return (
    <form className="bank-panel" onSubmit={handleSubmit} noValidate>
      <h2>İnternet Şubesi Girişi</h2>
      {notice && <p className="notice" role="status">{notice}</p>}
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
      <button type="submit" className="btn-primary btn-block" disabled={busy}>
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
