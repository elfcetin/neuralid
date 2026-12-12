import { useMemo, useState } from 'react';
import { fakeAccount, formatDate, formatIban, formatTRY } from '../fakeAccount';
import { DASHBOARD_STEPS } from '../instructions';
import { Logger } from '../../logging/Logger';
import { useEventCapture } from '../../logging/useEventCapture';
import InstructionCard from './InstructionCard';

const UNAVAILABLE = 'Bu bölüm prototipte kullanılamıyor.';

// DASHBOARD segmenti. Veriler hesap sahibinin koduna göre tohumlanmış sahte veridir.
function DashboardPage({ username, busy, onTransfer, onLogout }) {
  const account = useMemo(() => fakeAccount(username), [username]);
  const [note, setNote] = useState(null);
  const areaRef = useEventCapture(Logger.getInstance());

  return (
    <div ref={areaRef} className="dashboard">
      <InstructionCard>
        <ol className="instruction-steps">
          {DASHBOARD_STEPS.map((step) => <li key={step}>{step}</li>)}
        </ol>
      </InstructionCard>

      <div className="dashboard-grid">
        <nav className="bank-menu" aria-label="Ana menü">
          <button type="button" id="menu-accounts" className="menu-item" aria-current="page">Hesaplarım</button>
          <button type="button" id="menu-transfer" className="menu-item" onClick={onTransfer} disabled={busy}>
            Para Gönder
          </button>
          <button type="button" id="menu-cards" className="menu-item" onClick={() => setNote(UNAVAILABLE)}>Kartlarım</button>
          <button type="button" id="menu-settings" className="menu-item" onClick={() => setNote(UNAVAILABLE)}>Ayarlar</button>
          <button type="button" id="menu-logout" className="menu-item menu-item-muted" onClick={onLogout}>Çıkış Yap</button>
        </nav>

        <div className="dashboard-main">
          <h2 className="dashboard-greeting">Hoş geldiniz, {username}</h2>
          {note && <p className="notice" role="status">{note}</p>}

          <section className="balance-card" aria-labelledby="balance-title">
            <p id="balance-title" className="balance-label">Vadesiz TL Hesabı</p>
            <p className="balance-amount">{formatTRY(account.balance)}</p>
            <p className="balance-iban">{formatIban(account.iban)}</p>
          </section>

          <section className="transactions" aria-labelledby="transactions-title">
            <h3 id="transactions-title">Son işlemler</h3>
            <ul className="transaction-list">
              {account.transactions.map((t) => (
                <li key={t.id} className="transaction">
                  <span className="transaction-date">{formatDate(t.date)}</span>
                  <span className="transaction-desc">{t.description}</span>
                  <span className={`transaction-amount ${t.amount < 0 ? 'is-debit' : 'is-credit'}`}>
                    {t.amount > 0 ? '+' : ''}{formatTRY(t.amount)}
                  </span>
                </li>
              ))}
            </ul>
          </section>
        </div>
      </div>
    </div>
  );
}

export default DashboardPage;
