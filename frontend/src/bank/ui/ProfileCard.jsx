import { profileCard } from '../progress';

// "Profiliniz" kartı: başlık ve "1 / 5 oturum", noktalı gösterge (tamamlananlar dolu), altında ne kaldığı;
// Stroop bu oturumda atlandıysa kartın altında küçük not. Gösterge ekran okuyucuya progressbar olarak,
// değeri metinle okunur; noktaların kendisi gizli.
function ProfileCard({ profile, lang }) {
  const card = profileCard(profile, lang);
  if (!card) return null;
  const dots = Array.from({ length: card.total }, (_, i) => i < card.done);
  return (
    <div className="profile-progress" data-testid="profile-progress">
      <section className={`profile-card${card.ready ? ' profile-card-ready' : ''}`} aria-labelledby="profile-card-title">
        <div className="profile-card-head">
          <h3 id="profile-card-title" className="profile-card-title">{card.title}</h3>
          <span className="profile-card-count" aria-hidden="true">{card.count}</span>
        </div>
        <div
          className="profile-dots"
          role="progressbar"
          aria-labelledby="profile-card-title"
          aria-valuemin={0}
          aria-valuemax={card.total}
          aria-valuenow={card.done}
          aria-valuetext={card.progressLabel}
        >
          {dots.map((filled, i) => (
            <span key={i} className={`profile-dot${filled ? ' profile-dot-filled' : ''}`} aria-hidden="true" />
          ))}
          <span className="visually-hidden">{card.progressLabel}</span>
        </div>
        <p className="profile-card-hint">{card.hint}</p>
      </section>
      {card.note && <p className="profile-card-note">{card.note}</p>}
    </div>
  );
}

export default ProfileCard;
