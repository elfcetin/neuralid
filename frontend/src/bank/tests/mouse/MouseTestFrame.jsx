import { useState } from 'react';
import { useText } from '../../../i18n/language';
import { AlertIcon } from '../../../ui/icons';
import TestFrame from '../../ui/TestFrame';
import InputDeviceChoice from './InputDeviceChoice';
import { loadInputDevice, saveInputDevice } from './inputDevice';
import { MIN_WINDOW } from './mouse';
import { createRecorder } from './recorder';
import { useWindowFits } from './useWindowFits';

/**
 * Üç fare testinin ortak çerçevesi: TestFrame (geniş), cihaz seçimi (askDevice: ilk fare testi), pencere
 * küçükse uyarı, olay kaydı. Test içeriği render prop'tur: children({ recorder, device, onDone }).
 * "Devam" test bitince (onDone) açılır ve onComplete'e kaydı verir: { task, events }; App onu segment kapanmadan sunucuya gönderir.
 */
const TEXT = {
  tr: {
    tooSmall: (w, h) => <>Bu test için pencere en az <strong>{w}×{h}</strong> piksel olmalı. Pencereyi büyütün ya da tarayıcının yakınlaştırmasını azaltın; test alanı kendiliğinden açılır.</>,
  },
  en: {
    tooSmall: (w, h) => <>This test needs a window of at least <strong>{w}×{h}</strong> pixels. Enlarge the window or zoom the browser out; the test area will appear by itself.</>,
  },
};

function MouseTestFrame({ task, title, instructions, askDevice = false, index = 1, total = 1, busy, onComplete, children }) {
  const t = useText(TEXT);
  const [recorder] = useState(() => createRecorder(task));
  const [device, setDevice] = useState(loadInputDevice);
  const [done, setDone] = useState(false);
  const fits = useWindowFits();

  function chooseDevice(value) {
    saveInputDevice(value);
    setDevice(value);
  }

  const sizeWarning = !fits && (
    <div className="callout callout-warning" role="alert">
      <span className="callout-icon" aria-hidden="true"><AlertIcon size={18} /></span>
      <p>{t.tooSmall(MIN_WINDOW.width, MIN_WINDOW.height)}</p>
    </div>
  );

  return (
    <TestFrame
      className="test-frame-mouse"
      title={title}
      index={index}
      total={total}
      busy={busy}
      canStart={!askDevice || device !== null}
      canContinue={done}
      onContinue={() => onComplete?.(recorder.snapshot())}
      instructions={(
        <>
          {instructions}
          {askDevice && <InputDeviceChoice value={device} onChange={chooseDevice} idPrefix={`${task}-device`} />}
          {sizeWarning}
        </>
      )}
    >
      {fits ? children({ recorder, device, onDone: () => setDone(true) }) : sizeWarning}
    </TestFrame>
  );
}

export default MouseTestFrame;
