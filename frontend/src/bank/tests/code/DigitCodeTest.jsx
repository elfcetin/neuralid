import { useEffect, useRef, useState } from 'react';
import { useText } from '../../../i18n/language';
import { Logger } from '../../../logging/Logger';
import { useEventCapture } from '../../../logging/useEventCapture';
import TestFrame from '../../ui/TestFrame';
import { CODE_FIELD, CODE_LENGTH, MAX_ATTEMPTS, digitsOnly, initialState, isNumpadKey, parseCodes, submit } from './code';

const TEXT = {
  tr: {
    feedback: {
      correct: 'Doğru. Sıradaki kod:',
      wrong: 'Kod eşleşmedi, aynı kodu yeniden yazın.',
      skipped: `${MAX_ATTEMPTS} denemede eşleşmedi; sıradaki koda geçildi.`,
      numpad: 'Sayı tuş takımı kapalı: üst sıradaki rakam tuşlarını kullanın.',
    },
    title: 'Kod girişi',
    intro: (n) => <>Ekranda sırayla <strong>{n} kod</strong> göreceksiniz, her biri {CODE_LENGTH} rakam. Kodu kutuya yazıp <strong>Enter</strong>'a basın.</>,
    rules: [
      <>Her zamanki hızınızda yazın. <strong>Üst sıradaki rakam tuşlarını kullanın</strong>; sayı tuş takımı (Numpad) bu testte kapalı.</>,
      'Yanlış yazarsanız Backspace ile düzeltebilirsiniz. Eşleşmeyen kod yeniden istenir.',
    ],
    missing: 'Kodlar sunucudan gelmedi. “Devam” ile bu testi geçebilirsiniz.',
    done: 'Tamamlandı. “Devam” ile geçebilirsiniz.',
    progress: (i, n) => `Kod ${i}/${n}`,
    target: (digits) => `Yazılacak kod: ${digits}`,
    label: 'Kodu yazın, Enter\'a basın',
  },
  en: {
    feedback: {
      correct: 'Correct. Next code:',
      wrong: 'The code did not match; type the same code again.',
      skipped: `No match in ${MAX_ATTEMPTS} attempts; moved on to the next code.`,
      numpad: 'The numeric keypad is off: use the number keys in the top row.',
    },
    title: 'Code entry',
    intro: (n) => <>You will see <strong>{n} codes</strong> one after another, each {CODE_LENGTH} digits long. Type the code into the box and press <strong>Enter</strong>.</>,
    rules: [
      <>Type at your normal speed. <strong>Use the number keys in the top row</strong>; the numeric keypad is off in this test.</>,
      'If you make a mistake you can correct it with Backspace. A code that does not match is asked again.',
    ],
    missing: 'The codes did not arrive from the server. You can skip this test with “Continue”.',
    done: 'Done. You can move on with “Continue”.',
    progress: (i, n) => `Code ${i}/${n}`,
    target: (digits) => `Code to type: ${digits}`,
    label: 'Type the code and press Enter',
  },
};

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
  const t = useText(TEXT);
  const areaRef = useEventCapture(Logger.getInstance());
  const codes = parseCodes(content);
  const [state, setState] = useState(initialState);
  const done = codes.length > 0 && state.index >= codes.length;
  const missing = codes.length === 0;

  const instructions = (
    <>
      <p>{t.intro(codes.length || 6)}</p>
      <ul>{t.rules.map((rule, i) => <li key={i}>{rule}</li>)}</ul>
    </>
  );

  return (
    <div ref={areaRef}>
      <TestFrame title={t.title} instructions={instructions} index={index} total={total} busy={busy}
        canContinue={missing || done} onContinue={onComplete}>
        {missing && (
          <p className="callout callout-danger" role="alert">{t.missing}</p>
        )}
        {!missing && <CodeBoard codes={codes} state={state} onState={setState} done={done} t={t} />}
      </TestFrame>
    </div>
  );
}

// Yalnızca test başladıktan sonra bağlanır: odak burada verilir ki FOCUS olayı (alan işareti) yakalansın
function CodeBoard({ codes, state, onState, done, t }) {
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
    return <p className="callout callout-success code-done" role="status">{t.done}</p>;
  }
  const code = codes[state.index];
  return (
    <div className="code-test">
      <p className="code-progress">{t.progress(state.index + 1, codes.length)}</p>
      <p className="code-target" aria-label={t.target(code.split('').join(' '))} data-testid="code-target"
        onCopy={(e) => e.preventDefault()}>
        {code.split('').map((d, i) => <span key={i} className="code-digit">{d}</span>)}
      </p>
      <label className="field-label" htmlFor={CODE_FIELD}>{t.label}</label>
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
        {state.feedback ? t.feedback[state.feedback] : ' '}
      </p>
    </div>
  );
}

export default DigitCodeTest;
