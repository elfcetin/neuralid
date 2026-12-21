import { useState } from 'react';
import { useLang, useText } from '../../i18n/language';
import * as bankApi from '../../services/bankApi';
import { isValidParticipantCode, normalizeParticipantCode } from '../../services/participantId';
import { errorMessage } from '../errors';
import { MAX_PASSWORD, passwordChecks, passwordError, passwordHint } from '../password';
import { CheckIcon, DotIcon } from '../../ui/icons';
import TextField from './TextField';

// İlk giriş: kullanıcı adı (= kendi katılımcı kodu) ve demo şifresi (iki kez).
// Kayıt ekranı bir segment değil; davranışı kaydedilmez. Testlerin içerik dili (paragraf, Stroop) kayıttaki
// arayüz dilidir ve hesapla birlikte sabitlenir (sunucu: bank_account.language).
const TEXT = {
  tr: {
    eyebrow: 'Adım 2 · Kayıt',
    title: 'Hesap oluştur',
    lead: 'İlk kez katılıyorsanız bir demo hesabı oluşturun. Kullanıcı adınız, kendi katılımcı kodunuzdur',
    leadTail: 'Şifrenizi de not alın; sonraki oturumlarda aynı kod ve şifreyle gireceksiniz.',
    language: 'Testleriniz Türkçe olacak (paragraf ve Stroop). Bu, hesapla birlikte sabitlenir.',
    username: 'Kullanıcı adı',
    usernameError: 'Kullanıcı adınız katılımcı kodunuzdur (ör. P07).',
    password: 'Demo şifresi',
    repeat: 'Demo şifresi (tekrar)',
    mismatch: 'Şifreler aynı değil.',
    creating: 'Oluşturuluyor…',
    create: 'Hesabı oluştur',
    haveAccount: 'Hesabınız var mı?',
    signIn: 'Giriş yapın',
    rules: 'Şifre kuralları',
    met: ' (sağlandı)',
    notYet: ' (henüz değil)',
  },
  en: {
    eyebrow: 'Step 2 · Sign up',
    title: 'Create an account',
    lead: 'If this is your first time, create a demo account. Your username is your own participant code',
    leadTail: 'Write down your password too; you will sign in with the same code and password in later sessions.',
    language: 'Your tests will be in English (paragraph and Stroop). This is fixed with the account.',
    username: 'Username',
    usernameError: 'Your username is your participant code (e.g. P07).',
    password: 'Demo password',
    repeat: 'Demo password (again)',
    mismatch: 'The passwords do not match.',
    creating: 'Creating…',
    create: 'Create account',
    haveAccount: 'Already have an account?',
    signIn: 'Sign in',
    rules: 'Password rules',
    met: ' (met)',
    notYet: ' (not yet)',
  },
};

function RegisterPage({ actorCode, consentGiven, onRegistered, onShowLogin }) {
  const t = useText(TEXT);
  const { lang } = useLang();
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [repeat, setRepeat] = useState('');
  const [errors, setErrors] = useState({});
  const [formError, setFormError] = useState(null);
  const [busy, setBusy] = useState(false);

  function validate() {
    const next = {};
    if (!isValidParticipantCode(username)) next.username = t.usernameError;
    const invalidPassword = passwordError(password, lang);
    if (invalidPassword) next.password = invalidPassword;
    if (repeat !== password) next.repeat = t.mismatch;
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
        language: lang,
      });
      onRegistered(result.username);
    } catch (err) {
      setFormError(errorMessage(err, lang));
      setBusy(false);
    }
  }

  return (
    <form className="panel" onSubmit={handleSubmit} noValidate aria-labelledby="register-title">
      <header className="panel-head">
        <p className="eyebrow">{t.eyebrow}</p>
        <h2 id="register-title">{t.title}</h2>
        <p className="panel-lead">
          {t.lead}{actorCode ? <>: <strong className="mono">{actorCode}</strong></> : null}. {t.leadTail}
        </p>
        <p className="field-hint register-language">{t.language}</p>
      </header>
      <TextField
        id="username"
        label={t.username}
        value={username}
        onChange={(e) => setUsername(e.target.value)}
        maxLength={40}
        autoCapitalize="characters"
        error={errors.username}
      />
      <TextField
        id="password"
        label={t.password}
        type="password"
        autoComplete="new-password"
        value={password}
        onChange={(e) => setPassword(e.target.value)}
        maxLength={MAX_PASSWORD}
        hint={passwordHint(lang)}
        details={<PasswordRules password={password} t={t} lang={lang} />}
        error={errors.password}
      />
      <TextField
        id="password-repeat"
        label={t.repeat}
        type="password"
        autoComplete="new-password"
        value={repeat}
        onChange={(e) => setRepeat(e.target.value)}
        maxLength={MAX_PASSWORD}
        error={errors.repeat}
      />
      {formError && <p className="form-error" role="alert">{formError}</p>}
      <button type="submit" className="btn btn-primary btn-lg btn-block" disabled={busy}>
        {busy ? t.creating : t.create}
      </button>
      <p className="panel-switch">
        {t.haveAccount}{' '}
        <button type="button" className="btn-link" onClick={onShowLogin}>{t.signIn}</button>
      </p>
    </form>
  );
}

// Şifre kuralları, yazdıkça işaretlenir. Kayıt ekranı bir segment değil: anlık geri bildirim ölçümü etkilemez.
function PasswordRules({ password, t, lang }) {
  return (
    <ul className="password-rules" aria-label={t.rules}>
      {passwordChecks(password, lang).map((check) => (
        <li key={check.key} className={check.ok ? 'is-met' : undefined}>
          <span className="password-rule-icon" aria-hidden="true">
            {check.ok ? <CheckIcon size={14} strokeWidth={2.4} /> : <DotIcon size={14} />}
          </span>
          {check.label}
          <span className="visually-hidden">{check.ok ? t.met : t.notYet}</span>
        </li>
      ))}
    </ul>
  );
}

export default RegisterPage;
