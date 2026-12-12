import { useState } from 'react';
import { TRANSFER_INSTRUCTION } from '../instructions';
import { validateTransfer } from '../transferForm';
import { Logger } from '../../logging/Logger';
import { useEventCapture } from '../../logging/useEventCapture';
import InstructionCard from './InstructionCard';
import TextField from './TextField';

const EMPTY = { recipient: '', iban: '', amount: '', description: '' };

// TRANSFER segmenti. Form içeriği tarayıcıda kalır; onSubmit yalnızca "gönderildi" der.
// Açıklama alanı hassas değil: talimattaki sabit, kurgusal metin yazılır ve ham tuş kaydedilir.
// description: o metin, sunucudan (GET /bank/instructions).
function TransferPage({ description, busy, onSubmit }) {
  const [values, setValues] = useState(EMPTY);
  const [errors, setErrors] = useState({});
  const areaRef = useEventCapture(Logger.getInstance());

  function bind(name) {
    return {
      value: values[name],
      onChange: (e) => setValues((v) => ({ ...v, [name]: e.target.value })),
      error: errors[name],
    };
  }

  function handleSubmit(e) {
    e.preventDefault();
    const next = validateTransfer(values);
    setErrors(next);
    if (Object.keys(next).length === 0) onSubmit();
  }

  return (
    <div ref={areaRef} className="transfer">
      <InstructionCard>
        <p>Aşağıdaki bilgileri forma <strong>kendiniz yazarak</strong> girin:</p>
        <dl className="instruction-values">
          <dt>Alıcı</dt><dd>{TRANSFER_INSTRUCTION.recipient}</dd>
          <dt>IBAN</dt><dd className="mono">{TRANSFER_INSTRUCTION.iban}</dd>
          <dt>Tutar</dt><dd>{TRANSFER_INSTRUCTION.amount} TL</dd>
          <dt>Açıklama</dt><dd>{description}</dd>
        </dl>
      </InstructionCard>

      <form className="bank-panel bank-panel-wide" onSubmit={handleSubmit} noValidate>
        <h2>Para Gönder</h2>
        <p className="panel-lead">Vadesiz TL Hesabı'ndan IBAN'a transfer</p>
        <TextField id="recipient" label="Alıcı adı soyadı" maxLength={70} {...bind('recipient')} />
        <TextField
          id="iban"
          label="Alıcı IBAN"
          className="text-input mono"
          maxLength={40}
          autoCapitalize="characters"
          placeholder="TR"
          {...bind('iban')}
        />
        <TextField id="amount" label="Tutar (TL)" inputMode="decimal" maxLength={15} placeholder="0,00" {...bind('amount')} />
        <TextField id="description" label="Açıklama" maxLength={140} sensitive={false} {...bind('description')} />
        <button type="submit" className="btn-primary btn-block" disabled={busy}>
          {busy ? 'Gönderiliyor…' : 'Gönder'}
        </button>
      </form>
    </div>
  );
}

export default TransferPage;
