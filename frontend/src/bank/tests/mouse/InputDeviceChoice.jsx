import { InputDevice, SAME_DEVICE_NOTE } from './inputDevice';

const OPTIONS = [
  { value: InputDevice.MOUSE, label: 'Fare' },
  { value: InputDevice.TRACKPAD, label: 'Trackpad (dokunmatik yüzey)' },
];

// "Fare mi, trackpad mi kullanıyorsunuz?" seçimi ve aynı cihaz notu. idPrefix: aynı sayfada iki kez
// kullanılırsa radyo kimlikleri çakışmasın.
function InputDeviceChoice({ value, onChange, idPrefix = 'input-device' }) {
  return (
    <fieldset className="device-choice">
      <legend>Fare mi, trackpad mi kullanıyorsunuz?</legend>
      <div className="device-choice-options">
        {OPTIONS.map((o) => (
          <label key={o.value} className="checkbox-row" htmlFor={`${idPrefix}-${o.value}`}>
            <input id={`${idPrefix}-${o.value}`} type="radio" name={idPrefix} value={o.value}
              checked={value === o.value} onChange={() => onChange(o.value)} />
            <span>{o.label}</span>
          </label>
        ))}
      </div>
      <p className="field-hint">{SAME_DEVICE_NOTE} Fare testleri bu cihazla yapılır.</p>
    </fieldset>
  );
}

export default InputDeviceChoice;
