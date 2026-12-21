#!/usr/bin/env bash
# algo-v2 analizi için bütün segmentleri (davranış vektörü + doğrulama + risk + kritik katman) ve profilleri
# neuralid-db container'ındaki bir YEREL veritabanından aktarır. Çıktı analysis/data/ altına (git'e girmez:
# gerçek katılımcı verisi). Neon'a bağlanmaz; yalnızca container içindeki yerel sokete.
#
# Kullanım: DB_NAME=neuralid_algo_trial DB_USER=neuralid_algo ./analysis/algo_v2/export_algo.sh
set -euo pipefail

CONTAINER="${CONTAINER:-neuralid-db}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OUT_DIR="${OUT_DIR:-$SCRIPT_DIR/../data}"
mkdir -p "$OUT_DIR"

run() {
  printf '%s\n' "$1" | docker exec -i -e DB_NAME="${DB_NAME:-}" -e DB_USER="${DB_USER:-}" "$CONTAINER" \
    sh -c 'psql -X -q -At -F"|" -v ON_ERROR_STOP=1 -U "${DB_USER:-$POSTGRES_USER}" -d "${DB_NAME:-$POSTGRES_DB}"'
}

# Segment başına bir satır, açılış sırasıyla. Sütunlar critical_mirror.load() ile aynı sırada.
run "SELECT bs.bank_session_id, bs.account_id, bs.actor_id, p.synthetic, bs.mode, t.task_type, ts.session_id,
  ts.started_at, coalesce(sv.status, ''), coalesce(r.behavior_score::text, ''), coalesce(r.segment_risk::text, ''),
  coalesce(r.risk_score::text, ''), coalesce(r.critical::text, ''), array_to_string(bv.feature_names, ','),
  array_to_string(bv.features, ',', 'NaN')
FROM task_session ts JOIN task t ON t.task_id = ts.task_id
JOIN bank_session bs ON bs.bank_session_id = ts.bank_session_id
JOIN participant p ON p.participant_id = bs.actor_id
JOIN behavior_vector bv ON bv.session_id = ts.session_id
LEFT JOIN session_verification sv ON sv.session_id = ts.session_id
LEFT JOIN risk_assessment r ON r.session_id = ts.session_id
ORDER BY bs.started_at, ts.started_at, ts.session_id" > "$OUT_DIR/algo_segments.txt"

run "SELECT participant_id, task_type, array_to_string(session_ids, ',') FROM participant_profile" \
  > "$OUT_DIR/algo_profiles.txt"

echo "$(wc -l < "$OUT_DIR/algo_segments.txt") segment, $(wc -l < "$OUT_DIR/algo_profiles.txt") profil -> $OUT_DIR"
