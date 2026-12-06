#!/usr/bin/env bash
# İşlenmiş davranış vektörlerini neuralid-db container'ından CSV'ye aktarır.
# Çıktı: analysis/data/vectors.csv (git'e girmez; gerçek katılımcı verisi).
#
# Kullanım: ./analysis/export.sh   (repo kökünden ya da analysis/ içinden)
set -euo pipefail

CONTAINER="${CONTAINER:-neuralid-db}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OUT_DIR="$SCRIPT_DIR/data"
OUT_FILE="$OUT_DIR/vectors.csv"

mkdir -p "$OUT_DIR"

# Satır başına bir oturum. Sadece PROCESSED olan ve motor özelliklerini içeren
# (dwellMeanMs; #32 sonrası çıkarılmış) vektörler alınır.
# \copy tek satırda olmalı (psql meta-komutu).
SQL=$(cat <<'EOF'
\copy (SELECT ts.participant_id, ts.session_id, t.task_type, ts.submitted_at, bv.feature_names, bv.features FROM behavior_vector bv JOIN task_session ts ON ts.session_id = bv.session_id JOIN task t ON t.task_id = ts.task_id WHERE ts.status = 'PROCESSED' AND 'dwellMeanMs' = ANY (bv.feature_names) ORDER BY ts.participant_id, ts.submitted_at) TO STDOUT WITH (FORMAT csv, HEADER true)
EOF
)

# Kullanıcı/DB adı container'ın kendi env'lerinden okunur (tek tırnak: host'ta genişletilmez).
TMP_FILE="$(mktemp "$OUT_DIR/.vectors.XXXXXX")"
trap 'rm -f "$TMP_FILE"' EXIT

printf '%s\n' "$SQL" | docker exec -i "$CONTAINER" \
  sh -c 'psql -X -q -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' > "$TMP_FILE"

mv "$TMP_FILE" "$OUT_FILE"
trap - EXIT

ROWS=$(($(wc -l < "$OUT_FILE") - 1))
echo "$ROWS oturum -> $OUT_FILE"
