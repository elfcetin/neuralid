import { useEffect, useRef, useState } from 'react';
import { Logger } from '../../../logging/Logger';
import { useEventCapture } from '../../../logging/useEventCapture';
import TestFrame from '../../ui/TestFrame';
import { CODE_FIELD, CODE_LENGTH, MAX_ATTEMPTS, digitsOnly, initialState, isNumpadKey, parseCodes, submit } from './code';

const FEEDBACK = Object.freeze({
  correct: 'Doğru. Sıradaki kod:',
  wrong: 'Kod eşleşmedi, aynı kodu yeniden yazın.',
  skipped: `${MAX_ATTEMPTS} denemede eşleşmedi; sıradaki koda geçildi.`,
  numpad: 'Sayı tuş takımı kapalı: üst sıradaki rakam tuşlarını kullanın.',
});

/**
 * Kod girişi testi (DIGIT_CODE). Kodlar sunucudan gelir (segment açılınca content; tek kaynak backend
 * DigitCodeFeatureExtractor.CODES). Ekranda bir kod görünür; katılımcı onu alana yazıp Enter'a basar. Kodlar
 * sabit olduğu için alan hassas değildir: tuşların kendisi kaydedilir (rakam geçiş süreleri için).
 *
 * - Alana yalnızca rakam girer, en çok altı (maxLength). Yapıştırma engellenir ama PASTE kaydedilir.
 * - Yanlış kod temizlenir ve aynı kod yeniden istenir; üç yanlıştan sonra sıradakine geçilir. Kurallar
 *   backend'in yeniden kurduğu kurallarla aynıdır (code.js).
 * - Yalnızca üst sıradaki rakam tuşları: sayı tuş takımı (Numpad, NumpadEnter dahil) engellenir, uyarı
 *   gösterilir. Engellenen basış kaydedilir (KeyboardEvent.code ile) ama sunucu yok sayar. Animasyon ya da
 *   gecikme yok.
 */
function DigitCodeTest({ content, index = 1, total = 1, busy, onComplete }) {
  const areaRef = useEventCapture(Logger.getInstance());
  const codes = parseCodes(content);
  const [state, setState] = useState(initialState);
  const done = codes.length > 0 && state.index >= codes.length;
  const missing = codes.length === 0;

  const instructions = (
    <>
      <p>
        Ekranda sırayla <strong>{codes.length || 6} kod</strong> göreceksiniz, her biri {CODE_LENGTH} rakam.
        Kodu kutuya yazıp <strong>Enter</strong>'a basın.
      </p>
      <ul>
        <li>Her zamanki hızınızda yazın. <strong>Üst sıradaki rakam tuşlarını kullanın</strong>; sayı tuş takımı (Numpad) bu testte kapalı.</li>
        <li>Yanlış yazarsanız Backspace ile düzeltebilirsiniz. Eşleşmeyen kod yeniden istenir.</li>
      </ul>
    </>
  );

  return (
    <div ref={areaRef}>
      <TestFrame title="Kod girişi" instructions={instructions} index={index} total={total} busy={busy}
        canContinue={missing || done} onContinue={onComplete}>
        {missing && (
          <p className="callout callout-danger" role="alert">
            Kodlar sunucudan gelmedi. “Devam” ile bu testi geçebilirsiniz.
          </p>
        )}
        {!missing && <CodeBoard codes={codes} state={state} onState={setState} done={done} />}
      </TestFrame>
    </div>
  );
}

// Yalnızca test başladıktan sonra bağlanır: odak burada verilir ki FOCUS olayı (alan işareti) yakalansın
function CodeBoard({ codes, state, onState, done }) {
  const inputRef = useRef(null);
  const [value, setValue] = useState('');
  useEffect(() => {
    inputRef.current?.focus();
  }, []);

  function handleKeyDown(e) {
    if (isNumpadKey(e.code)) {
      e.preventDefault();
      onState({ ...state, feedback: 'numpad' });
      return;
    }
    if (e.key !== 'Enter') return;
    e.preventDefault();
    const next = submit(state, codes, value);
    if (next.clear) setValue('');
    onState({ index: next.index, attempts: next.attempts, wrong: next.wrong, feedback: next.feedback });
  }

  if (done) {
    return <p className="callout callout-success code-done" role="status">Tamamlandı. “Devam” ile geçebilirsiniz.</p>;
  }
  const code = codes[state.index];
  return (
    <div className="code-test">
      <p className="code-progress">Kod {state.index + 1}/{codes.length}</p>
      <p className="code-target" aria-label={`Yazılacak kod: ${code.split('').join(' ')}`} data-testid="code-target"
        onCopy={(e) => e.preventDefault()}>
        {code.split('').map((d, i) => <span key={i} className="code-digit">{d}</span>)}
      </p>
      <label className="field-label" htmlFor={CODE_FIELD}>Kodu yazın, Enter'a basın</label>
      <input
        ref={inputRef}
        id={CODE_FIELD}
        className="text-input code-input"
        type="text"
        inputMode="numeric"
        autoComplete="off"
        autoCorrect="off"
        spellCheck={false}
        maxLength={CODE_LENGTH}
        value={value}
        onChange={(e) => setValue(digitsOnly(e.target.value))}
        onKeyDown={handleKeyDown}
        onPaste={(e) => e.preventDefault()}
        onDrop={(e) => e.preventDefault()}
        data-nid-field={CODE_FIELD}
        aria-describedby="code-feedback"
      />
      <p id="code-feedback" className="field-hint code-feedback" data-feedback={state.feedback ?? undefined}>
        {state.feedback ? FEEDBACK[state.feedback] : ' '}
      </p>
    </div>
  );
}

export default DigitCodeTest;
