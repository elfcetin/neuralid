import { useEffect, useMemo, useRef, useState } from 'react';
import { Logger } from '../../logging/Logger';
import { useEventCapture } from '../../logging/useEventCapture';
import TestFrame from '../ui/TestFrame';
import { PARAGRAPH_FIELD, compareTyped } from './paragraph';

/**
 * Tasarlanmış paragraf yazma testi (PARAGRAPH). Paragraf sunucudan gelir (segment açılınca content;
 * tek kaynak backend ParagraphFeatureExtractor.TEXT). Metin sabit olduğu için alan hassas değildir:
 * tuşların kendisi kaydedilir (harf çifti geçiş süreleri için gerekli).
 *
 * - Paragraf seçilemez ve kopyalanamaz; yapıştırma engellenir ama PASTE olayı yine kaydedilir.
 * - Enter satır açmaz (tek paragraf). Yazım denetimi, otomatik düzeltme ve büyük harf kapalı:
 *   tarayıcının metne dokunması ritmi bozardı.
 * - Hata engellemez; paragrafın sonuna gelinince (COMPLETE_RATIO) "Devam" açılır.
 */
function ParagraphTest({ content, index = 1, total = 1, busy, onComplete }) {
  const areaRef = useEventCapture(Logger.getInstance());
  const [value, setValue] = useState('');
  const result = useMemo(() => compareTyped(content, value), [content, value]);
  const missing = !content;

  const instructions = (
    <>
      <p>
        Birazdan kısa bir paragraf göreceksiniz. Onu altındaki kutuya, <strong>her zamanki hızınızda</strong> yazın.
      </p>
      <ul>
        <li>Hız yarışı değil; acele etmeyin, yavaşlamaya da çalışmayın.</li>
        <li>Hata yaparsanız düzeltebilirsiniz; düzeltmeden devam etmek de sorun değil.</li>
        <li>Kopyalayıp yapıştırmayın. Paragrafın sonuna gelince “Devam”a basın.</li>
      </ul>
    </>
  );

  return (
    <div ref={areaRef}>
      <TestFrame
        title="Paragraf yazma"
        instructions={instructions}
        index={index}
        total={total}
        busy={busy}
        canContinue={missing || result.complete}
        onContinue={onComplete}
      >
        {missing ? (
          <p className="callout callout-danger" role="alert">
            Paragraf metni sunucudan gelmedi. “Devam” ile bu testi geçebilirsiniz.
          </p>
        ) : (
          <ParagraphInput result={result} value={value} onChange={setValue} />
        )}
      </TestFrame>
    </div>
  );
}

// Yalnızca test başladıktan sonra bağlanır: odak burada verilir ki FOCUS olayı (alan işareti) yakalansın
function ParagraphInput({ result, value, onChange }) {
  const inputRef = useRef(null);
  useEffect(() => {
    inputRef.current?.focus();
  }, []);

  function handleKeyDown(e) {
    if (e.key === 'Enter') e.preventDefault();
  }

  return (
    <div className="paragraph-test">
      <p className="paragraph-target" aria-label="Yazılacak paragraf" data-testid="paragraph-target"
        onCopy={(e) => e.preventDefault()} onCut={(e) => e.preventDefault()}>
        {result.marks.map((m, i) => (
          <span key={i} className="paragraph-char" data-state={m.state}>{m.ch}</span>
        ))}
      </p>
      <label className="field-label" htmlFor={PARAGRAPH_FIELD}>Yazdığınız metin</label>
      <textarea
        ref={inputRef}
        id={PARAGRAPH_FIELD}
        className="text-input paragraph-input"
        rows={5}
        value={value}
        onChange={(e) => onChange(e.target.value)}
        onKeyDown={handleKeyDown}
        onPaste={(e) => e.preventDefault()}
        onDrop={(e) => e.preventDefault()}
        maxLength={result.total + 80}
        autoComplete="off"
        autoCorrect="off"
        autoCapitalize="off"
        spellCheck={false}
        data-nid-field={PARAGRAPH_FIELD}
        aria-describedby="paragraph-progress"
      />
      <p id="paragraph-progress" className="field-hint paragraph-progress">
        {result.typed}/{result.total} karakter
        {result.errors > 0 && <> · {result.errors} farklı karakter</>}
      </p>
    </div>
  );
}

export default ParagraphTest;
