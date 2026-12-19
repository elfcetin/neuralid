// Etiketli metin alanı. data-nid-field (alan id'si) ve data-nid-sensitive (tuşun kendisi değil
// yalnızca kategorisi kaydedilir) logging/captureEvents tarafından okunur. Alanlar varsayılan olarak
// hassastır; ham tuş için açıkça sensitive={false} gerekir.
// details: alanın altındaki ek açıklama (ör. şifre kuralları listesi); input aria-describedby ile bağlanır.
function TextField({ id, label, hint, error, details, sensitive = true, ...inputProps }) {
  const describedBy = [hint && `${id}-hint`, details && `${id}-details`, error && `${id}-error`]
    .filter(Boolean).join(' ') || undefined;
  return (
    <div className="field">
      <label className="field-label" htmlFor={id}>{label}</label>
      <input
        id={id}
        className="text-input"
        type="text"
        autoComplete="off"
        spellCheck={false}
        data-nid-field={id}
        data-nid-sensitive={sensitive ? '' : undefined}
        aria-invalid={error ? true : undefined}
        aria-describedby={describedBy}
        {...inputProps}
      />
      {hint && <p id={`${id}-hint`} className="field-hint">{hint}</p>}
      {details && <div id={`${id}-details`} className="field-details">{details}</div>}
      {error && <p id={`${id}-error`} className="field-hint status-error">{error}</p>}
    </div>
  );
}

export default TextField;
