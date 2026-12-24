import { useText } from '../../../i18n/language';
import { InputDevice } from './inputDevice';

const TEXT = {
  tr: {
    legend: 'Fare mi, trackpad mi kullanıyorsunuz?',
    options: { [InputDevice.MOUSE]: 'Fare', [InputDevice.TRACKPAD]: 'Trackpad (dokunmatik yüzey)' },
    hint: 'Her oturumda aynı cihazı kullanın. Fare testleri bu cihazla yapılır.',
  },
  en: {
    legend: 'Are you using a mouse or a trackpad?',
    options: { [InputDevice.MOUSE]: 'Mouse', [InputDevice.TRACKPAD]: 'Trackpad (touchpad)' },
    hint: 'Use the same device in every session. The mouse tests are done with this device.',
  },
};

// "Fare mi, trackpad mi kullanıyorsunuz?" seçimi ve aynı cihaz notu. idPrefix: aynı sayfada iki kez
// kullanılırsa radyo kimlikleri çakışmasın.
function InputDeviceChoice({ value, onChange, idPrefix = 'input-device' }) {
  const t = useText(TEXT);
  return (
    <fieldset className="device-choice">
      <legend>{t.legend}</legend>
      <div className="device-choice-options">
        {[InputDevice.MOUSE, InputDevice.TRACKPAD].map((device) => (
          <label key={device} className="checkbox-row" htmlFor={`${idPrefix}-${device}`}>
            <input id={`${idPrefix}-${device}`} type="radio" name={idPrefix} value={device}
              checked={value === device} onChange={() => onChange(device)} />
            <span>{t.options[device]}</span>
          </label>
        ))}
      </div>
      <p className="field-hint">{t.hint}</p>
    </fieldset>
  );
}

export default InputDeviceChoice;
