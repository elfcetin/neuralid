import ResultButton from './ResultButton';

// Transfer durduruldu (yalnızca demo modu): risk kararıyla ya da SMS denemeleri bittiği için.
// Nedenler demo izleyicisi için gösterilir.
function BlockedPage({ risk, wrongCodes, onExit }) {
  const reasons = risk?.reasons ?? [];
  return (
    <section className="bank-panel result result-blocked" aria-labelledby="blocked-title">
      <div className="result-icon" aria-hidden="true">!</div>
      <h2 id="blocked-title">Transfer durduruldu</h2>
      <p>
        {wrongCodes
          ? 'Doğrulama kodu çok kez hatalı girildiği için oturumunuz durduruldu ve hiçbir transfer gönderilmedi.'
          : 'Bu işlem, hesabınızın güvenliği için durduruldu ve gönderilmedi.'}
        {' '}Gerçek bir bankada bu noktada müşteri hizmetleri sizinle iletişime geçerdi.
      </p>
      {reasons.length > 0 && (
        <div className="result-reasons">
          <p className="result-reasons-title">{wrongCodes ? 'Doğrulama istenmesinin nedenleri' : 'Karar nedenleri'}</p>
          <ul>
            {reasons.map((r) => <li key={`${r.kind}-${r.segments?.join() ?? ''}-${r.feature ?? r.rule ?? ''}`}>{r.text}</li>)}
          </ul>
        </div>
      )}
      <ResultButton onClick={onExit}>Çıkış yap</ResultButton>
    </section>
  );
}

export default BlockedPage;
