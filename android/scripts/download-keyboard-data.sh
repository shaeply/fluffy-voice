#!/usr/bin/env bash
# Downloads the keyboard data (suggestion/correction dictionaries, swipe model
# files, ExecuTorch AAR) that is not tracked in this fork's git: 17 binary
# files, ~88 MB total. They are packed into the APK at build time.
# Sources are pinned by SHA-256 so a truncated or tampered download fails loud.
# Upstream copy: github.com/amidexe/govorun-lite (main).
set -euo pipefail

BASE_URL="${KEYBOARD_DATA_BASE_URL:-https://raw.githubusercontent.com/amidexe/govorun-lite/main}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_DIR="$(cd "$SCRIPT_DIR/../.." && pwd)"
cd "$REPO_DIR"

# path|sha256
FILES=(
  "android/embedded-keyboard/src/main/assets/keyboard/english-suggestions.rup|173f62761901e4bccd6301d400136d48a6cdbbd389490c933db6b306d3720007"
  "android/embedded-keyboard/src/main/assets/keyboard/russian-case-forms.bin|faf50152778b702bc3b415e79475ba889c56226acbaa30273e9b62cc76e53535"
  "android/embedded-keyboard/src/main/assets/keyboard/russian-conversation.ruc|456bcf143eb384df7cfff18dba7ac8cbc214c4931662a718de6e707b8f98a495"
  "android/embedded-keyboard/src/main/assets/keyboard/russian-correction.rur|595938c234eded2a6747de2ba7b84960cebc0a90a1eddb85ca25ca18330f0af1"
  "android/embedded-keyboard/src/main/assets/keyboard/russian-dialogue-predictions.bin|9679ffad745e5f5ace4af0787ffdb1846d61626686cd63c1669b010691761c0a"
  "android/embedded-keyboard/src/main/assets/keyboard/russian-literal-forms.bin|b2d840495294c2de49a649f298a5401bf1650d68fd03819469b3ee8838e65d04"
  "android/embedded-keyboard/src/main/assets/keyboard/russian-standalone-correction.cws|3bb0f2f72313bc38589337bf76bcb2306401e2d6f19a4f72981ee54d3a9fa281"
  "android/embedded-keyboard/src/main/assets/keyboard/russian-suggestions.ruc|65c87172c83824b1bf66bf2a9d498b985497b32131167b59d8f887fae157e145"
  "android/embedded-keyboard/src/main/assets/keyboard/russian-suggestions.rup|aa49d3d5079d8541b76e9e1995e8c799c57b8a512d11a38bd1f1f79e93452e80"
  "android/embedded-keyboard/swipe/data/swipe-en/beam.dat|9a2ac1b3207d6cbf50006dae3f581c71f0dc20800f79d73e9c840e2eadd89f55"
  "android/embedded-keyboard/swipe/data/swipe-ru/beam.dat|10bcf24ce0507a0202f948e93765d7c4b936291fd9051683096a1e2cd76b3af9"
  "android/embedded-keyboard/swipe/data/swipe-ru/context-neural.dat|0ccd95c0312b4e249fd16e76abaa4b58a8a8a8f083a045763c99966e2a2cc6ba"
  "android/embedded-keyboard/swipe/data/swipe-ru/context.dat|02925fd1a0175332df61e77cc496094902f202fa7b5ac8dcf1c828d68779bd09"
  "android/embedded-keyboard/swipe/data/swipe-ru/model_fp32.pte|725242bab5d14345e96ff214e8de2bfbc1f962c232d320df9c24cb82ffd1fbaf"
  "android/embedded-keyboard/swipe/data/swipe-ru/spelling.dat|678aa206be322f267a152ac8cd116e6cf2b5d1f3e974c193c5be59944d2529c4"
  "android/embedded-keyboard/swipe/data/swipe-ru/words.dat|eecdedb618a8aa0f02d703d5068c95d481c74353d81280e9ff1b9dc98586404a"
  "android/embedded-keyboard/swipe/runtime/executorch-android-arm64.aar|deba711527941183a9525d8fef3868e1ab15f0fce216ee2af60cd4e6869c0337"
)

sha256_file() {
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$1" | awk '{print $1}'
  else
    shasum -a 256 "$1" | awk '{print $1}'
  fi
}

for entry in "${FILES[@]}"; do
  path="${entry%%|*}"
  expected="${entry#*|}"
  if [[ -f "$path" ]] && [[ "$(sha256_file "$path")" == "$expected" ]]; then
    echo "OK     $path"
    continue
  fi
  mkdir -p "$(dirname "$path")"
  temporary="$(mktemp "$path.download.XXXXXX")"
  trap '[[ -z "${temporary:-}" ]] || rm -f -- "${temporary}"' EXIT
  echo "Fetch  $path"
  attempt=1
  until curl --fail --location --proto '=https' --tlsv1.2 --silent --show-error \
      --output "$temporary" "$BASE_URL/$path"; do
    if [[ "$attempt" -ge 3 ]]; then
      echo "Download failed after $attempt attempts: $path" >&2
      exit 1
    fi
    sleep 2
    attempt=$((attempt + 1))
  done
  actual="$(sha256_file "$temporary")"
  if [[ "$actual" != "$expected" ]]; then
    echo "SHA-256 mismatch for $path" >&2
    echo "  expected $expected" >&2
    echo "  got      $actual" >&2
    exit 1
  fi
  mv -f -- "$temporary" "$path"
  temporary=""
  trap - EXIT
  echo "OK     $path"
done

echo "Keyboard data ready."
