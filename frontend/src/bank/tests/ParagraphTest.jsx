import { useEffect, useMemo, useRef, useState } from 'react';
import { EventType } from '../../logging/EventType';
import { createEvent } from '../../logging/InteractionEvent';
import { Logger } from '../../logging/Logger';
import { useEventCapture } from '../../logging/useEventCapture';
import { useText } from '../../i18n/language';
import { KeyboardIcon } from '../../ui/icons';
import TestFrame from '../ui/TestFrame';
import { PARAGRAPH_FIELD, RESET_MARKER, compareTyped, offersRetry } from './paragraph';

/**
 * Tasarlanmış paragraf yazma testi (PARAGRAPH). Paragraf sunucudan gelir (segment açılınca content;
 * tek kaynak backend ParagraphFeatureExtractor.TEXT). Metin sabit olduğu için alan hassas değildir:
 * tuşların kendisi kaydedilir (harf çifti geçiş süreleri için gerekli).
 *
 * - Paragraf seçilemez ve kopyalanamaz; yapıştırma engellenir ama PASTE olayı yine kaydedilir.
 * - Enter satır açmaz (tek paragraf). Yazım denetimi, otomatik düzeltme ve büyük harf kapalı:
 *   tarayıcının metne dokunması ritmi bozardı.
 * - Hata engellemez; metnin sonuna gelinince "Devam" açılır. Doğruluk %80'in altındaysa nazik bir uyarı ve bir
 *   kez "Baştan yaz" hakkı (zorunlu değil, "Devam" açık kalır). Baştan yazarken FOCUS RESET_MARKER kaydedilir;
 *   alan yeniden açılıp odaklanınca FOCUS "paragraph" gelir.
 * - Ölçümü etkileyecek animasyon ya da gecikme yok.
 */
// Klavye notu içeriğin diline göre: Türkçe paragraf Türkçe Q ister (kategoriler karakterden), İngilizce
// paragrafta kategoriler fiziksel tuştan hesaplanır, her düzen olur (backend PhysicalKeyboard)
const TEXT = {
  tr: {
    title: 'Paragraf yazma',
    intro: <>Birazdan kısa bir paragraf göreceksiniz. Onu altındaki kutuya, <strong>her zamanki hızınızda</strong> yazın.</>,
    keyboard: { tr: 'Bu test Türkçe Q klavye gerektirir.', en: 'Paragraf İngilizce; her klavye düzeni olur. Her oturumda aynı klavyeyi kullanın.' },
    rules: [
      'Hız yarışı değil; acele etmeyin, yavaşlamaya da çalışmayın.',
      'Hata yaparsanız düzeltebilirsiniz; düzeltmeden devam etmek de sorun değil.',
      'Kopyalayıp yapıştırmayın. Paragrafın sonuna gelince “Devam”a basın.',
    ],
    missing: 'Paragraf metni sunucudan gelmedi. “Devam” ile bu testi geçebilirsiniz.',
    accuracy: (pct) => <>Yazdığınız metnin doğruluğu <strong>%{pct}</strong>. Sorun değil; isterseniz paragrafı bir kez baştan yazabilirsiniz. Ya da “Devam” ile geçebilirsiniz.</>,
    retry: 'Baştan yaz',
    targetLabel: 'Yazılacak paragraf',
    inputLabel: 'Yazdığınız metin',
    progress: (typed, totalChars) => `${typed}/${totalChars} karakter`,
    errors: (n) => ` · ${n} farklı karakter`,
  },
  en: {
    title: 'Paragraph typing',
    intro: <>You will see a short paragraph. Type it into the box below <strong>at your normal speed</strong>.</>,
    keyboard: { tr: 'This test requires a Turkish Q keyboard.', en: 'The paragraph is in English; any keyboard layout works. Use the same keyboard in every session.' },
    rules: [
      'It is not a race; don’t rush, and don’t try to slow down either.',
      'You can correct mistakes; carrying on without correcting is fine too.',
      'Don’t copy and paste. When you reach the end of the paragraph, press “Continue”.',
    ],
    missing: 'The paragraph text did not arrive from the server. You can skip this test with “Continue”.',
    accuracy: (pct) => <>Your text was <strong>{pct}%</strong> accurate. That’s fine; you can type the paragraph again once if you like, or skip with “Continue”.</>,
    retry: 'Type it again',
    targetLabel: 'Paragraph to type',
    inputLabel: 'Your text',
    progress: (typed, totalChars) => `${typed}/${totalChars} characters`,
    errors: (n) => ` · ${n} different ${n === 1 ? 'character' : 'characters'}`,
  },
};

function ParagraphTest({ content, language, index = 1, total = 1, busy, onComplete }) {
  const t = useText(TEXT);
  const areaRef = useEventCapture(Logger.getInstance());
  const [value, setValue] = useState('');
  const [retried, setRetried] = useState(false);
  const result = useMemo(() => compareTyped(content, value), [content, value]);
  const missing = !content;

  function handleRetry() {
    Logger.getInstance().onInteraction(createEvent(EventType.FOCUS, RESET_MARKER));
    setRetried(true);
    setValue('');
  }

  const instructions = (
    <>
      <p>{t.intro}</p>
      <p className="callout callout-info paragraph-keyboard-note" role="note">
        <span className="callout-icon" aria-hidden="true"><KeyboardIcon size={18} /></span>
        <strong>{t.keyboard[language === 'en' ? 'en' : 'tr']}</strong>
      </p>
      <ul>{t.rules.map((rule) => <li key={rule}>{rule}</li>)}</ul>
    </>
  );

  return (
    <div ref={areaRef}>
      <TestFrame
        title={t.title}
        instructions={instructions}
        index={index}
        total={total}
        busy={busy}
        canContinue={missing || result.complete}
        onContinue={onComplete}
      >
        {missing ? (
          <p className="callout callout-danger" role="alert">{t.missing}</p>
        ) : (
          <>
            <ParagraphInput key={retried ? 'retry' : 'first'} result={result} value={value} onChange={setValue} t={t}
              lang={language === 'en' ? 'en' : 'tr'} />
            {offersRetry(result, retried) && (
              <div className="callout callout-warning paragraph-retry" role="status">
                <p>{t.accuracy(Math.round(result.accuracy * 100))}</p>
                <button type="button" className="btn btn-ghost" onClick={handleRetry} disabled={busy}>{t.retry}</button>
              </div>
            )}
          </>
        )}
      </TestFrame>
    </div>
  );
}

// Yalnızca test başladıktan sonra bağlanır: odak burada verilir ki FOCUS olayı (alan işareti) yakalansın
// lang: paragrafın dili (ekran okuyucu doğru telaffuz etsin)
function ParagraphInput({ result, value, onChange, t, lang }) {
  const inputRef = useRef(null);
  useEffect(() => {
    inputRef.current?.focus();
  }, []);

  function handleKeyDown(e) {
    if (e.key === 'Enter') e.preventDefault();
  }

  return (
    <div className="paragraph-test">
      <p className="paragraph-target" aria-label={t.targetLabel} data-testid="paragraph-target" lang={lang}
        onCopy={(e) => e.preventDefault()} onCut={(e) => e.preventDefault()}>
        {result.marks.map((m, i) => (
          <span key={i} className="paragraph-char" data-state={m.state}>{m.ch}</span>
        ))}
      </p>
      <label className="field-label" htmlFor={PARAGRAPH_FIELD}>{t.inputLabel}</label>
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
        {t.progress(result.typed, result.total)}
        {result.errors > 0 && t.errors(result.errors)}
      </p>
    </div>
  );
}

export default ParagraphTest;
