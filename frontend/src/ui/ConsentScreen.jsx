import { useState } from 'react';
import { isValidParticipantCode, normalizeParticipantCode } from '../services/participantId';
import { EventBuffer } from '../logging/EventBuffer';
import { useEventCapture } from '../logging/useEventCapture';

// onAccept(code, codeEntryEvents): codeEntryEvents = kod yazılırken tamponlanan olaylar
// (tuş kategorileri; kodun kendisi değil). App bunları CODE_ENTRY oturumuna gönderir.
function ConsentScreen({ onAccept }) {
  const [checked, setChecked] = useState(false);
  const [code, setCode] = useState('');
  // Ekran ömrü boyunca tek tampon ("Değiştir" ekranı yeniden kurar, tampon da sıfırlanır)
  const [buffer] = useState(() => new EventBuffer());
  const areaRef = useEventCapture(buffer);

  const codeValid = isValidParticipantCode(code);
  // Boşken hata gösterme; kullanıcı bir şey yazıp kural dışı kalırsa göster
  const showCodeError = code.trim() !== '' && !codeValid;

  function handleSubmit(e) {
    e.preventDefault();
    if (!checked || !codeValid) return;
    onAccept(normalizeParticipantCode(code), buffer.snapshot());
  }

  return (
    <form ref={areaRef} className="consent" onSubmit={handleSubmit} noValidate>
      <h2>Katılım Onayı</h2>
      <p>
        Bu çalışma, problem çözerken nasıl davrandığınızı (yazma, silme,
        duraklama gibi) inceleyerek bir "bilişsel imza" oluşturmayı amaçlar.
      </p>
      <ul className="consent-list">
        <li>Adınız, e-postanız veya IP adresiniz kaydedilmez; size verilen katılımcı kodu kimliğinizin yerine geçer.</li>
        <li>Yazdığınız cevaplar, tuşlar ve fare hareketleri kaydedilir; katılımcı kodunuzun kendisi kaydedilmez.</li>
        <li>Veriler yalnızca akademik amaçla kullanılır.</li>
        <li>İstediğiniz zaman çalışmadan ayrılabilirsiniz.</li>
      </ul>

      <div className="field">
        <label className="field-label" htmlFor="participant-code">Katılımcı kodu</label>
        <input
          id="participant-code"
          className="text-input"
          type="text"
          value={code}
          onChange={(e) => setCode(e.target.value)}
          data-nid-field="participant-code"
          data-nid-sensitive=""
          placeholder="ör. P07"
          maxLength={40}
          autoComplete="off"
          autoCapitalize="characters"
          spellCheck={false}
          aria-invalid={showCodeError ? true : undefined}
          aria-describedby={showCodeError ? 'participant-code-hint participant-code-error' : 'participant-code-hint'}
        />
        <p id="participant-code-hint" className="field-hint">
          Kodu araştırmacı verir. Adınızı yazmayın.
        </p>
        {showCodeError && (
          <p id="participant-code-error" className="field-hint status-error" role="alert">
            Kod 2–20 karakter olmalı; yalnızca harf (A–Z), rakam ve tire içerebilir.
          </p>
        )}
      </div>

      <label className="checkbox-row" htmlFor="consent-checkbox">
        <input
          id="consent-checkbox"
          type="checkbox"
          checked={checked}
          onChange={(e) => setChecked(e.target.checked)}
        />
        <span>Bilgilendirmeyi okudum ve katılmayı kabul ediyorum.</span>
      </label>
      <button type="submit" className="btn-primary" disabled={!checked || !codeValid}>
        Başla
      </button>
    </form>
  );
}

export default ConsentScreen;
