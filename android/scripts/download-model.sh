#!/usr/bin/env bash
# Downloads the Fluffy model pack from the GitHub release "model-gigaam-v4" of
# shaeply/fluffy-voice: GigaAM v4 encoder + patched decoder + tokens. Model
# files do not live in git (the encoder alone is 243 MB, and GitHub rejects
# pushed files over 100 MB) - the release is their single source of truth,
# mirroring upstream Govorun's model-gigaam-v3 release pattern. Every file
# is verified against the release SHA256SUMS.txt, so a truncated or tampered
# download fails loud. The sherpa-onnx / ONNX Runtime AARs are committed in
# app/libs; they are fetched from the release only if the pack contains them.
set -euo pipefail

RELEASE_TAG="${FLUFFY_MODEL_TAG:-model-gigaam-v4}"
BASE_URL="${FLUFFY_MODEL_BASE_URL:-https://github.com/shaeply/fluffy-voice/releases/download/${RELEASE_TAG}}"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ANDROID_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
MODEL_DEST="${ANDROID_DIR}/app/src/main/assets/models/gigaam-v4"
LIBS_DEST="${ANDROID_DIR}/app/libs"

MODEL_FILES=(encoder.int8.onnx decoder.onnx tokens.txt)
LIB_FILES=(sherpa-onnx.aar onnxruntime-android.aar)

sha256_file() {
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$1" | awk '{print $1}'
  else
    shasum -a 256 "$1" | awk '{print $1}'
  fi
}

fetch_one() {
  # $1 = file name, $2 = destination dir, $3 = expected sha256 from SHA256SUMS.txt
  local name="$1" dest_dir="$2" expected="$3"
  local dest="${dest_dir}/${name}"
  if [[ -f "${dest}" ]] && [[ "$(sha256_file "${dest}")" == "${expected}" ]]; then
    echo "OK     ${name} (already present)"
    return 0
  fi
  echo "Fetch  ${name}"
  curl --fail --location --proto '=https' --tlsv1.2 --silent --show-error \
    --retry 3 --output "${dest_dir}/.${name}.tmp" "${BASE_URL}/${name}"
  if [[ "$(sha256_file "${dest_dir}/.${name}.tmp")" != "${expected}" ]]; then
    rm -f -- "${dest_dir}/.${name}.tmp"
    echo "SHA-256 mismatch for ${name}" >&2
    exit 1
  fi
  mv -- "${dest_dir}/.${name}.tmp" "${dest}"
  echo "OK     ${name}"
}

mkdir -p "${MODEL_DEST}" "${LIBS_DEST}"

WORK="$(mktemp -d)"
trap 'rm -rf -- "${WORK}"' EXIT

echo "Fetch  SHA256SUMS.txt from ${BASE_URL}"
curl --fail --location --proto '=https' --tlsv1.2 --silent --show-error \
  --retry 3 --output "${WORK}/SHA256SUMS.txt" "${BASE_URL}/SHA256SUMS.txt"

expected_for() {
  awk -v f="$1" '$2 == f {print $1}' "${WORK}/SHA256SUMS.txt"
}

for name in "${MODEL_FILES[@]}"; do
  exp="$(expected_for "${name}")"
  [[ -n "${exp}" ]] || { echo "No SHA-256 entry for ${name} in SHA256SUMS.txt" >&2; exit 1; }
  fetch_one "${name}" "${MODEL_DEST}" "${exp}"
done

for name in "${LIB_FILES[@]}"; do
  exp="$(expected_for "${name}")"
  if [[ -z "${exp}" ]]; then
    echo "SKIP ${name} (not in release pack; AARs are committed in the repo)"
    continue
  fi
  fetch_one "${name}" "${LIBS_DEST}" "${exp}"
done

echo "Model pack ready:"
echo "  ${MODEL_DEST}"
echo "  ${LIBS_DEST}"
