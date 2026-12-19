import { useEffect, useState } from 'react';

const LOCK_MS = 800;

// Sonuç ekranlarının (bitiş, durduruldu) çıkış düğmesi. Ekran açılınca kısa süre kilitlidir: önceki
// ekranın düğmesine ("Doğrula", "Gönder") çift tıklanınca ikinci tık aynı yerde beliren bu düğmeye
// denk gelip sonucu göstermeden oturumu sıfırlıyordu.
function ResultButton({ onClick, children }) {
  const [locked, setLocked] = useState(true);

  useEffect(() => {
    const timer = setTimeout(() => setLocked(false), LOCK_MS);
    return () => clearTimeout(timer);
  }, []);

  return (
    <button type="button" className="btn btn-primary btn-lg" onClick={onClick} disabled={locked}>{children}</button>
  );
}

export default ResultButton;
