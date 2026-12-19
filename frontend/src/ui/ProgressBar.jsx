// İlerleme çubuğu: solda etiket, sağda "2/5 test" gibi sayaç. total 0 ise boş ama hatasız görünür.
function ProgressBar({ value, total, label, unit = '' }) {
  const percent = total > 0 ? Math.round((value / total) * 100) : 0;
  return (
    <div className="progress">
      <div className="progress-head">
        <span className="progress-label">{label}</span>
        <span className="progress-count">{value}/{total}{unit && ` ${unit}`}</span>
      </div>
      <div className="progress-track" role="progressbar" aria-label={label} aria-valuemin={0}
        aria-valuemax={total} aria-valuenow={value}>
        <div className="progress-fill" style={{ width: `${percent}%` }} />
      </div>
    </div>
  );
}

export default ProgressBar;
