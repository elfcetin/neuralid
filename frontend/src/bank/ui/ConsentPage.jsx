import { useState } from 'react';
import { isValidParticipantCode, normalizeParticipantCode } from '../../services/participantId';
import { AlertIcon, CheckIcon, KeyboardIcon, ListIcon, ShieldIcon } from '../../ui/icons';
import InputDeviceChoice from '../tests/mouse/InputDeviceChoice';
import { loadInputDevice, saveInputDevice } from '../tests/mouse/inputDevice';
import TextField from './TextField';

// Onay ve klavyedeki kişinin kendi kodu (actor). Hesap sahibi giriş ekranında ayrıca yazılır;
// ikisi farklıysa oturum saldırgan denemesi olarak etiketlenir. Onay, kayıt ve giriş isteğinde
// consentGiven olarak sunucuya gider. Fare/trackpad seçimi isteğe bağlıdır (fare testleri henüz bataryada değil);
// seçilirse sekme boyunca hatırlanır ve ilk fare testinde hazır gelir. "Renk görme güçlüğüm var" seçilirse
// giriş isteği skipStroop ile gider: sunucu Stroop'u o oturumun sırasından çıkarır ve seçimi oturuma yazar.
function ConsentPage({ onAccept }) {
  const [checked, setChecked] = useState(false);
  const [skipStroop, setSkipStroop] = useState(false);
  const [code, setCode] = useState('');
  const [device, setDevice] = useState(loadInputDevice);

  function chooseDevice(value) {
    saveInputDevice(value);
    setDevice(value);
  }

  const codeValid = isValidParticipantCode(code);
  const showCodeError = code.trim() !== '' && !codeValid;

  function handleSubmit(e) {
    e.preventDefault();
    if (!checked || !codeValid) return;
    onAccept({ actorCode: normalizeParticipantCode(code), consentGiven: checked, skipStroop });
  }

  return (
    <form className="panel panel-wide consent" onSubmit={handleSubmit} noValidate aria-labelledby="consent-title">
      <header className="panel-head">
        <p className="eyebrow">Adım 1 · Onam</p>
        <h2 id="consent-title">Katılım onayı</h2>
        <p className="panel-lead">
          Bu çalışmada bir kullanıcı adı ve şifreyle giriş yapacak, ardından kısa testleri sırayla
          tamamlayacaksınız. Amaç, kişilerin yazma ve fare kullanma alışkanlıklarından tanınıp
          tanınamayacağını incelemek.
        </p>
      </header>

      <ul className="consent-list">
        <li>
          <span className="consent-icon" aria-hidden="true"><ShieldIcon size={18} /></span>
          <span>Adınız, e-postanız veya IP adresiniz kaydedilmez; katılımcı kodunuz kimliğinizin yerine geçer.</span>
        </li>
        <li>
          <span className="consent-icon" aria-hidden="true"><ListIcon size={18} /></span>
          <span>
            Tuş vuruşlarının zamanlaması ve fare hareketleri kaydedilir. Kullanıcı adı ve şifre
            alanlarında hangi tuşa bastığınız kaydedilmez; yalnızca tuşun türü (harf, rakam…) ve zamanı
            kaydedilir.
          </span>
        </li>
        <li>
          <span className="consent-icon" aria-hidden="true"><KeyboardIcon size={18} /></span>
          <span>
            <strong>Bu çalışma Türkçe Q klavye gerektirir.</strong> Paragraf yazma testinde tuşların klavyedeki yeri ölçülür; başka bir
            düzen (ör. F klavye ya da İngilizce Q) sonuçları bozar.
          </span>
        </li>
        <li>
          <span className="consent-icon" aria-hidden="true"><CheckIcon size={18} /></span>
          <span>Veriler yalnızca akademik amaçla kullanılır. İstediğiniz zaman çalışmadan ayrılabilirsiniz.</span>
        </li>
      </ul>

      <InputDeviceChoice value={device} onChange={chooseDevice} idPrefix="consent-device" />

      <div className="callout callout-warning consent-warning" role="note">
        <span className="callout-icon" aria-hidden="true"><AlertIcon size={18} /></span>
        <p>
          <strong>Gerçek bir şifrenizi kullanmayın.</strong> Bu çalışmada belirlediğiniz şifre, saldırgan
          senaryosu için başka katılımcılara verilebilir.
        </p>
      </div>

      <div className="consent-form">
        <TextField
          id="actor-code"
          label="Kendi katılımcı kodunuz"
          value={code}
          onChange={(e) => setCode(e.target.value)}
          placeholder="ör. P07"
          maxLength={40}
          autoCapitalize="characters"
          hint="Araştırmacının size verdiği kod. Başka birinin hesabına giriş yapacak olsanız bile burada kendi kodunuzu yazın."
          error={showCodeError ? 'Kod 2–20 karakter olmalı; yalnızca harf (A–Z), rakam ve tire içerebilir.' : null}
        />

        <div className="consent-option">
          <label className="checkbox-row" htmlFor="consent-skip-stroop">
            <input id="consent-skip-stroop" type="checkbox" checked={skipStroop}
              onChange={(e) => setSkipStroop(e.target.checked)} aria-describedby="consent-skip-stroop-hint" />
            <span>Renk görme güçlüğüm var, Stroop testini atla</span>
          </label>
          <p id="consent-skip-stroop-hint" className="field-hint">
            Stroop testinde yazının rengine göre tuşa basılır. Renkleri ayırt etmekte güçlük çekiyorsanız bu
            seçeneği işaretleyin; test gösterilmez ve seçiminiz yalnızca bu oturumun bilgisi olarak kaydedilir.
          </p>
        </div>

        <label className="checkbox-row" htmlFor="consent-checkbox">
          <input id="consent-checkbox" type="checkbox" checked={checked} onChange={(e) => setChecked(e.target.checked)} />
          <span>Bilgilendirmeyi okudum ve katılmayı kabul ediyorum.</span>
        </label>
      </div>

      <div className="panel-actions">
        <button type="submit" className="btn btn-primary btn-lg" disabled={!checked || !codeValid}>Devam</button>
      </div>
    </form>
  );
}

export default ConsentPage;
