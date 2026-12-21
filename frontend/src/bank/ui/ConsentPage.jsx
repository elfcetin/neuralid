import { useState } from 'react';
import {
  generateParticipantCode, isValidParticipantCode, loadSavedCode, normalizeParticipantCode, saveCode,
} from '../../services/participantId';
import { STUDY } from '../../study';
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

function ConsentPage({ onAccept }) {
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
        <p className="eyebrow">Adım 1 · Onam</p>
        <h2 id="consent-title">Katılım onayı</h2>
        <p className="panel-lead">
          Bu çalışmada bir kullanıcı adı ve şifreyle giriş yapacak, ardından kısa testleri sırayla
          tamamlayacaksınız. Amaç, kişilerin yazma ve fare kullanma alışkanlıklarından tanınıp
          tanınamayacağını incelemek.
        </p>
      </header>

      <div className="callout callout-info consent-sessions" role="note">
        <p>
        Çalışma <strong>en az {STUDY.enrollSessions} oturumdan</strong> oluşur; her oturum yaklaşık{' '}
        {STUDY.sessionMinutes} dakika sürer. Oturumları farklı zamanlarda yapabilirsiniz; her seferinde aynı
        katılımcı kodu ve şifreyle girersiniz. Profiliniz ilk {STUDY.enrollSessions} oturumdan çıkarılır.
        </p>
      </div>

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
            kaydedilir. Paragraf ve kod testlerinde ekranda gösterilen metni yazarsınız; orada basılan tuşlar
            da kaydedilir. Ayrıca ekran boyutu ve fare/trackpad seçiminiz kaydedilir.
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
          <span>
            Veriler yalnızca akademik amaçla kullanılır. {STUDY.retention} {STUDY.access} İstediğiniz zaman
            çalışmadan ayrılabilirsiniz. {STUDY.rights}
          </span>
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
        <fieldset className="consent-kind">
          <legend className="field-label">Katılımcı kodunuz</legend>
          <label className="checkbox-row" htmlFor="consent-kind-new">
            <input id="consent-kind-new" type="radio" name="consent-kind" checked={kind === Kind.NEW}
              onChange={() => setKind(Kind.NEW)} />
            <span>İlk kez katılıyorum, bana bir kod verin</span>
          </label>
          <label className="checkbox-row" htmlFor="consent-kind-returning">
            <input id="consent-kind-returning" type="radio" name="consent-kind" checked={kind === Kind.RETURNING}
              onChange={() => setKind(Kind.RETURNING)} />
            <span>Daha önce katıldım ya da araştırmacı bana kod verdi</span>
          </label>
        </fieldset>

        {kind === Kind.NEW ? (
          <div className="consent-newcode">
            <p className="consent-newcode-label">Sizin kodunuz</p>
            <p className="consent-newcode-value" data-testid="new-code">{newCode}</p>
            <p className="field-hint">
              Bu kodu ve birazdan belirleyeceğiniz şifreyi bir yere yazın: sonraki oturumlarda aynı kodla
              gireceksiniz. Bu tarayıcı da kodunuzu hatırlar.{' '}
              <button type="button" className="btn-link" onClick={() => { setNewCode(generateParticipantCode()); setNoted(false); }}>
                Başka kod oluştur
              </button>
            </p>
            <label className="checkbox-row" htmlFor="consent-code-noted">
              <input id="consent-code-noted" type="checkbox" checked={noted} onChange={(e) => setNoted(e.target.checked)} />
              <span>Kodumu not aldım</span>
            </label>
          </div>
        ) : (
          <TextField
            id="actor-code"
            label="Kendi katılımcı kodunuz"
            value={code}
            onChange={(e) => setCode(e.target.value)}
            placeholder="ör. NID-7K3QP"
            maxLength={40}
            autoCapitalize="characters"
            hint={saved
              ? 'Bu tarayıcıda en son kullanılan kod yazıldı. Başka birinin hesabına giriş yapacak olsanız bile burada kendi kodunuz olmalı.'
              : 'Önceki oturumda kullandığınız ya da araştırmacının verdiği kod. Başka birinin hesabına giriş yapacak olsanız bile burada kendi kodunuzu yazın.'}
            error={showCodeError ? 'Kod 2–20 karakter olmalı; yalnızca harf (A–Z), rakam ve tire içerebilir.' : null}
          />
        )}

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
        <button type="submit" className="btn btn-primary btn-lg" disabled={!checked || !codeReady}>Devam</button>
      </div>
    </form>
  );
}

export default ConsentPage;
