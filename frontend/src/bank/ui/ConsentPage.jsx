import { useState } from 'react';
import {
  generateParticipantCode, isValidParticipantCode, loadSavedCode, normalizeParticipantCode, saveCode,
} from '../../services/participantId';
import { useLang, useText } from '../../i18n/language';
import { STUDY, study } from '../../study';
import { AlertIcon, CheckIcon, KeyboardIcon, ListIcon, ShieldIcon } from '../../ui/icons';
import InputDeviceChoice from '../tests/mouse/InputDeviceChoice';
import { loadInputDevice, saveInputDevice } from '../tests/mouse/inputDevice';
import TextField from './TextField';

// Onay ve klavyedeki kişinin kendi kodu (actor). Hesap sahibi giriş ekranında ayrıca yazılır;
// ikisi farklıysa oturum saldırgan denemesi olarak etiketlenir. Onay, kayıt ve giriş isteğinde
// consentGiven olarak sunucuya gider.
//
// Kod: ilk kez katılana burada üretilir (çakışmasın diye kişinin kendisi seçmez) ve "not aldım" onayı
// istenir; daha önce katılan ya da araştırmacıdan kod alan kodunu yazar. Kabul edilen kod bu tarayıcıda
// hatırlanır ve sonraki oturumda hazır gelir.
//
// Fare/trackpad seçimi isteğe bağlıdır; seçilirse sekme boyunca hatırlanır. "Renk görme güçlüğüm var"
// seçilirse giriş isteği skipStroop ile gider: sunucu Stroop'u o oturumun sırasından çıkarır.
const Kind = Object.freeze({ NEW: 'new', RETURNING: 'returning' });

const TEXT = {
  tr: {
    eyebrow: 'Adım 1 · Onam',
    title: 'Katılım onayı',
    lead: 'Bu çalışmada bir kullanıcı adı ve şifreyle giriş yapacak, ardından kısa testleri sırayla '
      + 'tamamlayacaksınız. Amaç, kişilerin yazma ve fare kullanma alışkanlıklarından tanınıp '
      + 'tanınamayacağını incelemek.',
    sessions: (n, m) => <>Çalışma <strong>en az {n} oturumdan</strong> oluşur; her oturum yaklaşık {m} dakika sürer. Oturumları farklı zamanlarda yapabilirsiniz; her seferinde aynı katılımcı kodu ve şifreyle girersiniz. Profiliniz ilk {n} oturumdan çıkarılır.</>,
    identity: 'Adınız, e-postanız veya IP adresiniz kaydedilmez; katılımcı kodunuz kimliğinizin yerine geçer.',
    recorded: 'Tuş vuruşlarının zamanlaması ve fare hareketleri kaydedilir. Kullanıcı adı ve şifre alanlarında '
      + 'hangi tuşa bastığınız kaydedilmez; yalnızca tuşun türü (harf, rakam…) ve zamanı kaydedilir. Paragraf ve '
      + 'kod testlerinde ekranda gösterilen metni yazarsınız; orada basılan tuşlar da kaydedilir. Ayrıca ekran '
      + 'boyutu ve fare/trackpad seçiminiz kaydedilir.',
    keyboard: <><strong>Bu çalışma Türkçe Q klavye gerektirir.</strong> Paragraf yazma testinde tuşların klavyedeki yeri ölçülür; başka bir düzen (ör. F klavye ya da İngilizce Q) sonuçları bozar.</>,
    academic: 'Veriler yalnızca akademik amaçla kullanılır.',
    leave: 'İstediğiniz zaman çalışmadan ayrılabilirsiniz.',
    realPassword: <><strong>Gerçek bir şifrenizi kullanmayın.</strong> Bu çalışmada belirlediğiniz şifre, saldırgan senaryosu için başka katılımcılara verilebilir.</>,
    codeLegend: 'Katılımcı kodunuz',
    kindNew: 'İlk kez katılıyorum, bana bir kod verin',
    kindReturning: 'Daha önce katıldım ya da araştırmacı bana kod verdi',
    yourCode: 'Sizin kodunuz',
    newCodeHint: 'Bu kodu ve birazdan belirleyeceğiniz şifreyi bir yere yazın: sonraki oturumlarda aynı kodla gireceksiniz. Bu tarayıcı da kodunuzu hatırlar.',
    anotherCode: 'Başka kod oluştur',
    noted: 'Kodumu not aldım',
    codeLabel: 'Kendi katılımcı kodunuz',
    codePlaceholder: 'ör. NID-7K3QP',
    savedHint: 'Bu tarayıcıda en son kullanılan kod yazıldı. Başka birinin hesabına giriş yapacak olsanız bile burada kendi kodunuz olmalı.',
    codeHint: 'Önceki oturumda kullandığınız ya da araştırmacının verdiği kod. Başka birinin hesabına giriş yapacak olsanız bile burada kendi kodunuzu yazın.',
    codeError: 'Kod 2–20 karakter olmalı; yalnızca harf (A–Z), rakam ve tire içerebilir.',
    skipStroop: 'Renk görme güçlüğüm var, Stroop testini atla',
    skipStroopHint: 'Stroop testinde yazının rengine göre tuşa basılır. Renkleri ayırt etmekte güçlük çekiyorsanız '
      + 'bu seçeneği işaretleyin; test gösterilmez ve seçiminiz yalnızca bu oturumun bilgisi olarak kaydedilir.',
    agree: 'Bilgilendirmeyi okudum ve katılmayı kabul ediyorum.',
    continue: 'Devam',
  },
  en: {
    eyebrow: 'Step 1 · Consent',
    title: 'Consent to take part',
    lead: 'In this study you will sign in with a username and password and then complete short tests in order. '
      + 'The aim is to find out whether people can be recognised by their typing and mouse habits.',
    sessions: (n, m) => <>The study takes <strong>at least {n} sessions</strong> of about {m} minutes each. You can do them at different times; each time you sign in with the same participant code and password. Your profile is built from your first {n} sessions.</>,
    identity: 'Your name, e-mail or IP address are not recorded; your participant code stands in for your identity.',
    recorded: 'Key timings and mouse movements are recorded. In the username and password fields the keys you press '
      + 'are not recorded, only the kind of key (letter, digit…) and its timing. In the paragraph and code tests '
      + 'you type the text shown on screen; the keys pressed there are recorded too. Your screen size and '
      + 'mouse/trackpad choice are also recorded.',
    keyboard: <><strong>Your test language is set when you create your account.</strong> If you sign up in English, the typing test is in English and works with any keyboard layout. Please use the same keyboard in every session.</>,
    academic: 'The data is used for academic purposes only.',
    leave: 'You can stop taking part at any time.',
    realPassword: <><strong>Do not use one of your real passwords.</strong> The password you choose here may be given to other participants for the attacker scenario.</>,
    codeLegend: 'Your participant code',
    kindNew: 'This is my first time, give me a code',
    kindReturning: 'I have taken part before, or a researcher gave me a code',
    yourCode: 'Your code',
    newCodeHint: 'Write down this code and the password you are about to choose: you will use the same code in later sessions. This browser will also remember your code.',
    anotherCode: 'Generate another code',
    noted: 'I have written down my code',
    codeLabel: 'Your own participant code',
    codePlaceholder: 'e.g. NID-7K3QP',
    savedHint: 'The code last used in this browser has been filled in. Even if you are going to sign in to someone else’s account, this must be your own code.',
    codeHint: 'The code you used in an earlier session or the one a researcher gave you. Even if you are going to sign in to someone else’s account, enter your own code here.',
    codeError: 'The code must be 2–20 characters: letters (A–Z), digits and hyphens only.',
    skipStroop: 'I have difficulty seeing colours, skip the Stroop test',
    skipStroopHint: 'In the Stroop test you press a key for the colour of the word. If you find it hard to tell '
      + 'colours apart, tick this option; the test will not be shown and your choice is recorded for this session only.',
    agree: 'I have read the information and agree to take part.',
    continue: 'Continue',
  },
};

function ConsentPage({ onAccept }) {
  const t = useText(TEXT);
  const { lang } = useLang();
  const terms = study(lang);
  const [saved] = useState(loadSavedCode);
  const [kind, setKind] = useState(saved ? Kind.RETURNING : Kind.NEW);
  const [newCode, setNewCode] = useState(generateParticipantCode);
  const [noted, setNoted] = useState(false);
  const [code, setCode] = useState(saved);
  const [checked, setChecked] = useState(false);
  const [skipStroop, setSkipStroop] = useState(false);
  const [device, setDevice] = useState(loadInputDevice);

  function chooseDevice(value) {
    saveInputDevice(value);
    setDevice(value);
  }

  const actorCode = kind === Kind.NEW ? newCode : code;
  const codeValid = isValidParticipantCode(actorCode);
  const codeReady = kind === Kind.NEW ? noted : codeValid;
  const showCodeError = kind === Kind.RETURNING && code.trim() !== '' && !codeValid;

  function handleSubmit(e) {
    e.preventDefault();
    if (!checked || !codeReady) return;
    const normalized = normalizeParticipantCode(actorCode);
    saveCode(normalized);
    onAccept({ actorCode: normalized, consentGiven: checked, skipStroop });
  }

  return (
    <form className="panel panel-wide consent" onSubmit={handleSubmit} noValidate aria-labelledby="consent-title">
      <header className="panel-head">
        <p className="eyebrow">{t.eyebrow}</p>
        <h2 id="consent-title">{t.title}</h2>
        <p className="panel-lead">{t.lead}</p>
      </header>

      <div className="callout callout-info consent-sessions" role="note">
        <p>{t.sessions(STUDY.enrollSessions, STUDY.sessionMinutes)}</p>
      </div>

      <ul className="consent-list">
        <li>
          <span className="consent-icon" aria-hidden="true"><ShieldIcon size={18} /></span>
          <span>{t.identity}</span>
        </li>
        <li>
          <span className="consent-icon" aria-hidden="true"><ListIcon size={18} /></span>
          <span>{t.recorded}</span>
        </li>
        <li>
          <span className="consent-icon" aria-hidden="true"><KeyboardIcon size={18} /></span>
          <span>{t.keyboard}</span>
        </li>
        <li>
          <span className="consent-icon" aria-hidden="true"><CheckIcon size={18} /></span>
          <span>{t.academic} {terms.retention} {terms.access} {t.leave} {terms.rights}</span>
        </li>
      </ul>

      <InputDeviceChoice value={device} onChange={chooseDevice} idPrefix="consent-device" />

      <div className="callout callout-warning consent-warning" role="note">
        <span className="callout-icon" aria-hidden="true"><AlertIcon size={18} /></span>
        <p>{t.realPassword}</p>
      </div>

      <div className="consent-form">
        <fieldset className="consent-kind">
          <legend className="field-label">{t.codeLegend}</legend>
          <label className="checkbox-row" htmlFor="consent-kind-new">
            <input id="consent-kind-new" type="radio" name="consent-kind" checked={kind === Kind.NEW}
              onChange={() => setKind(Kind.NEW)} />
            <span>{t.kindNew}</span>
          </label>
          <label className="checkbox-row" htmlFor="consent-kind-returning">
            <input id="consent-kind-returning" type="radio" name="consent-kind" checked={kind === Kind.RETURNING}
              onChange={() => setKind(Kind.RETURNING)} />
            <span>{t.kindReturning}</span>
          </label>
        </fieldset>

        {kind === Kind.NEW ? (
          <div className="consent-newcode">
            <p className="consent-newcode-label">{t.yourCode}</p>
            <p className="consent-newcode-value" data-testid="new-code">{newCode}</p>
            <p className="field-hint">
              {t.newCodeHint}{' '}
              <button type="button" className="btn-link" onClick={() => { setNewCode(generateParticipantCode()); setNoted(false); }}>
                {t.anotherCode}
              </button>
            </p>
            <label className="checkbox-row" htmlFor="consent-code-noted">
              <input id="consent-code-noted" type="checkbox" checked={noted} onChange={(e) => setNoted(e.target.checked)} />
              <span>{t.noted}</span>
            </label>
          </div>
        ) : (
          <TextField
            id="actor-code"
            label={t.codeLabel}
            value={code}
            onChange={(e) => setCode(e.target.value)}
            placeholder={t.codePlaceholder}
            maxLength={40}
            autoCapitalize="characters"
            hint={saved ? t.savedHint : t.codeHint}
            error={showCodeError ? t.codeError : null}
          />
        )}

        <div className="consent-option">
          <label className="checkbox-row" htmlFor="consent-skip-stroop">
            <input id="consent-skip-stroop" type="checkbox" checked={skipStroop}
              onChange={(e) => setSkipStroop(e.target.checked)} aria-describedby="consent-skip-stroop-hint" />
            <span>{t.skipStroop}</span>
          </label>
          <p id="consent-skip-stroop-hint" className="field-hint">{t.skipStroopHint}</p>
        </div>

        <label className="checkbox-row" htmlFor="consent-checkbox">
          <input id="consent-checkbox" type="checkbox" checked={checked} onChange={(e) => setChecked(e.target.checked)} />
          <span>{t.agree}</span>
        </label>
      </div>

      <div className="panel-actions">
        <button type="submit" className="btn btn-primary btn-lg" disabled={!checked || !codeReady}>{t.continue}</button>
      </div>
    </form>
  );
}

export default ConsentPage;
