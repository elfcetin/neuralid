// Etiketli metin alanı. data-nid-field (alan id'si) ve data-nid-sensitive (tuşun kendisi değil
// yalnızca kategorisi kaydedilir) logging/captureEvents tarafından okunur. Alanlar varsayılan olarak
// hassastır; ham tuş için açıkça sensitive={false} gerekir.
function TextField({ id, label, hint, error, sensitive = true, ...inputProps }) {
  const describedBy = [hint && `${id}-hint`, error && `${id}-error`].filter(Boolean).join(' ') || undefined;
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
      {error && <p id={`${id}-error`} className="field-hint status-error">{error}</p>}
    </div>
  );
}

export default TextField;
