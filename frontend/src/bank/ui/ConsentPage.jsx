import { useState } from 'react';
import { isValidParticipantCode, normalizeParticipantCode } from '../../services/participantId';
import TextField from './TextField';

// Onay ve klavyedeki kişinin kendi kodu (actor). Hesap sahibi giriş ekranında ayrıca yazılır;
// ikisi farklıysa oturum saldırgan denemesi olarak etiketlenir. Onay, kayıt ve giriş isteğinde
// consentGiven olarak sunucuya gider.
function ConsentPage({ onAccept }) {
  const [checked, setChecked] = useState(false);
  const [code, setCode] = useState('');

  const codeValid = isValidParticipantCode(code);
  const showCodeError = code.trim() !== '' && !codeValid;

  function handleSubmit(e) {
    e.preventDefault();
    if (!checked || !codeValid) return;
    onAccept({ actorCode: normalizeParticipantCode(code), consentGiven: checked });
  }

  return (
    <form className="bank-panel consent" onSubmit={handleSubmit} noValidate>
      <h2>Katılım Onayı</h2>
      <p>
        Bu çalışmada bir kullanıcı adı ve şifreyle giriş yapacak, ardından kısa testleri sırayla
        tamamlayacaksınız. Amaç, kişilerin yazma ve fare kullanma alışkanlıklarından tanınıp
        tanınamayacağını incelemek.
      </p>
      <ul className="consent-list">
        <li>Adınız, e-postanız veya IP adresiniz kaydedilmez; katılımcı kodunuz kimliğinizin yerine geçer.</li>
        <li>
          Tuş vuruşlarının zamanlaması ve fare hareketleri kaydedilir. Kullanıcı adı ve şifre
          alanlarında hangi tuşa bastığınız kaydedilmez; yalnızca tuşun türü (harf, rakam…) ve zamanı
          kaydedilir.
        </li>
        <li>Veriler yalnızca akademik amaçla kullanılır. İstediğiniz zaman çalışmadan ayrılabilirsiniz.</li>
      </ul>
      <p className="consent-warning" role="note">
        <strong>Gerçek bir şifrenizi kullanmayın.</strong> Bu çalışmada belirlediğiniz şifre, saldırgan
        senaryosu için başka katılımcılara verilebilir.
      </p>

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

      <label className="checkbox-row" htmlFor="consent-checkbox">
        <input id="consent-checkbox" type="checkbox" checked={checked} onChange={(e) => setChecked(e.target.checked)} />
        <span>Bilgilendirmeyi okudum ve katılmayı kabul ediyorum.</span>
      </label>
      <button type="submit" className="btn-primary" disabled={!checked || !codeValid}>Devam</button>
    </form>
  );
}

export default ConsentPage;
