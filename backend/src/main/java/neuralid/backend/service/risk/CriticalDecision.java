package neuralid.backend.service.risk;

// Kritik anomali katmanının oturum kararı; sıra önemli (oturum içinde düşmez, INSUFFICIENT_DATA hariç)
public enum CriticalDecision {
    INSUFFICIENT_DATA, NORMAL, HIGH_RISK, BLOCK
}
