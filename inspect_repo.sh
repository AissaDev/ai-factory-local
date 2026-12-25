#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
OUTPUT_FILE="${1:-REPO_STATE.md}"
if [[ "$OUTPUT_FILE" = /* ]]; then
  OUTPUT_PATH="$OUTPUT_FILE"
else
  OUTPUT_PATH="$ROOT_DIR/$OUTPUT_FILE"
fi
INCLUDE_SOURCE_CONTENTS="${INCLUDE_SOURCE_CONTENTS:-false}"

{
  echo "# Repository snapshot"
  echo
  echo "Generated: $(date -u +"%Y-%m-%dT%H:%M:%SZ")"
  echo
  echo "> This is a local diagnostic snapshot, not an authoritative project specification."
  echo "> Local data, datasets, model weights, environment files and build directories are excluded."
  echo
  echo "## File tree"
  echo
  find "$ROOT_DIR" \
    \( -type d \( \
      -name .git -o -name .idea -o -name node_modules -o -name target -o \
      -name dist -o -name .venv -o -name venv -o -name __pycache__ -o \
      -name data -o -name datasets -o -name artifacts -o -name outputs -o \
      -name ollama_data -o -name qdrant_storage \
    \) -prune \) -o \
    \( -type f -not -name '.env*' -not -name '*.pem' -not -name '*.key' -print \) \
    | sed "s#^$ROOT_DIR/##" | sort
  echo
} > "$OUTPUT_PATH"

if [[ "$INCLUDE_SOURCE_CONTENTS" == "true" ]]; then
  {
    echo "## Source excerpts"
    echo
    echo "> Source inclusion was explicitly enabled. Review this file before sharing it."
    echo
  } >> "$OUTPUT_PATH"

  while IFS= read -r -d '' source_file; do
    relative_path="${source_file#"$ROOT_DIR"/}"
    {
      echo "### $relative_path"
      echo
      cat "$source_file"
      echo
    } >> "$OUTPUT_PATH"
  done < <(
    find "$ROOT_DIR" \
      \( -type d \( \
        -name .git -o -name .idea -o -name node_modules -o -name target -o \
        -name dist -o -name .venv -o -name venv -o -name __pycache__ -o \
        -name data -o -name datasets -o -name artifacts -o -name outputs -o \
        -name ollama_data -o -name qdrant_storage \
      \) -prune \) -o \
      \( -type f \( -name '*.java' -o -name '*.js' -o -name '*.jsx' -o \
        -name '*.ts' -o -name '*.tsx' -o -name '*.py' -o -name '*.sh' -o \
        -name '*.xml' -o -name '*.properties' \) \
        -not -name '.env*' -not -name '*secret*' -not -name '*credential*' \
        -not -name '*.pem' -not -name '*.key' -print0 \)
  )
fi

echo "Snapshot written to: $OUTPUT_PATH"
