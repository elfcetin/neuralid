// Çalışma talimatı: bankanın parçası değil, araştırmanın. Görsel olarak da ayrı durur.
function InstructionCard({ title = 'Göreviniz', children }) {
  return (
    <aside className="instruction-card" aria-label="Görev talimatı">
      <p className="instruction-title">{title}</p>
      {children}
    </aside>
  );
}

export default InstructionCard;
