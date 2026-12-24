#!/usr/bin/env bash
# NeuralBank segmentlerini (risk kararı + davranış vektörü) neuralid-db container'ından CSV'ye aktarır.
# Çıktı: analysis/data/vectors.csv (git'e girmez; gerçek katılımcı verisi).
#
# Kullanım: ./analysis/export.sh   (repo kökünden ya da analysis/ içinden)
# Başka bir veritabanı (ör. yerel kopya): DB_NAME=neuralid_algo_base DB_USER=neuralid_algo OUT_FILE=... ./export.sh
# (container içinden yerel soket bağlantısı; varsayılan container'ın POSTGRES_DB / POSTGRES_USER'ı).
set -euo pipefail

CONTAINER="${CONTAINER:-neuralid-db}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OUT_DIR="$SCRIPT_DIR/data"
OUT_FILE="${OUT_FILE:-$OUT_DIR/vectors.csv}"

mkdir -p "$OUT_DIR"

# Satır başına bir segment (bataryadaki testler; eski DASHBOARD / TRANSFER da). Yalnızca:
#   * risk kararı olan segmentler (kapanmış ve işlenmiş),
#   * ENROLLING olmayanlar (profil kurulurken skor yok; bu segmentler profilin kendisi).
# participant_id: hesap sahibi (iddia edilen kimlik); actor: klavyedeki gerçek kişi.
# mode: COLLECTION ya da DEMO; ikisi de yazılır, seçim neuralbank_eval.py --modes ile (DEMO kararları uygulanmış,
#   akış müdahaleyle değişmiş olabilir).
# synthetic: hesap sahibi ya da actor simüle katılımcı (participant.synthetic; analysis/synthetic/generate.py).
# in_profile: segment hesap sahibinin o test tipindeki profilini kuran oturumlardan biri (ENROLLING olmayan bir
#   satırda true olmamalı; neuralbank_eval.py bunları değerlendirmeye almaz).
# language: hesabın içerik dili (bank_account.language, tr/en). Paragraf ve Stroop bu dilde; iki dilin
#           verisi ayrı değerlendirilmeli (load.filter_language).
# risk_score: o segmentten sonraki birikimli toplam risk (son segmentinki = oturumun toplam riski).
# \copy tek satırda olmalı (psql meta-komutu).
SQL=$(cat <<'EOF_SQL'
\copy (SELECT ts.participant_id, b.actor_id AS actor, b.genuine, b.mode, EXISTS (SELECT 1 FROM participant p WHERE p.participant_id IN (b.account_id, b.actor_id) AND p.synthetic) AS synthetic, (SELECT lower(ba.language) FROM bank_account ba WHERE ba.participant_id = b.account_id) AS language, ra.bank_session_id, ts.session_id, ra.segment, COALESCE(ts.submitted_at, ts.started_at) AS submitted_at, ra.profile_status, ra.behavior_score, ra.segment_risk, ra.rule_points, ra.risk_score, ra.action, ra.rules_fired, EXISTS (SELECT 1 FROM participant_profile pp WHERE pp.participant_id = b.account_id AND pp.task_type = ra.segment AND ts.session_id = ANY (pp.session_ids)) AS in_profile, COALESCE(bv.feature_names, '{}') AS feature_names, COALESCE(bv.features, '{}') AS features FROM risk_assessment ra JOIN task_session ts ON ts.session_id = ra.session_id JOIN bank_session b ON b.bank_session_id = ra.bank_session_id LEFT JOIN behavior_vector bv ON bv.session_id = ts.session_id WHERE ra.profile_status <> 'ENROLLING' ORDER BY ts.participant_id, b.started_at, ts.started_at) TO STDOUT WITH (FORMAT csv, HEADER true)
EOF_SQL
)

# Kullanıcı/DB adı container'ın kendi env'lerinden okunur (tek tırnak: host'ta genişletilmez).
TMP_FILE="$(mktemp "$OUT_DIR/.vectors.XXXXXX")"
trap 'rm -f "$TMP_FILE"' EXIT

printf '%s\n' "$SQL" | docker exec -i -e DB_NAME="${DB_NAME:-}" -e DB_USER="${DB_USER:-}" "$CONTAINER" \
  sh -c 'psql -X -q -v ON_ERROR_STOP=1 -U "${DB_USER:-$POSTGRES_USER}" -d "${DB_NAME:-$POSTGRES_DB}"' > "$TMP_FILE"

mv "$TMP_FILE" "$OUT_FILE"
trap - EXIT

ROWS=$(($(wc -l < "$OUT_FILE") - 1))
echo "$ROWS segment -> $OUT_FILE"
