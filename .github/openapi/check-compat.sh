#!/usr/bin/env bash
# 기준 커밋의 docs/openapi.json과 지금 파일을 비교해, 화면을 깨뜨리는 변경이면 실패한다. (docs/openapi.md "호환성 비교")
# 사용법: .github/openapi/check-compat.sh <기준 커밋>   예: origin/develop
set -euo pipefail

base=${1:?기준 커밋을 적는다. 예: origin/develop}
cd "$(dirname "$0")/../.."
spec=docs/openapi.json
allowed=.github/openapi/allowed-changes.txt

version=1.46.0
sha256=f426537c8798109d096d2b72e63b02bfcc1de03f3b732c215032b872f76b39c9

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

# 기준 커밋에 파일이 없거나 도구를 받지 못하면 여기서 실패한다. 건너뛰지 않는다.
git show "$base:$spec" > "$tmp/base-original.json"
git show "$base:$allowed" > "$tmp/base-allowed.txt"
curl -fsSL --retry 3 -o "$tmp/oasdiff.tar.gz" \
  "https://github.com/oasdiff/oasdiff/releases/download/v$version/oasdiff_${version}_linux_amd64.tar.gz"
echo "$sha256  $tmp/oasdiff.tar.gz" | sha256sum --check --quiet
tar -xzf "$tmp/oasdiff.tar.gz" -C "$tmp" oasdiff

# 오류 코드 추가는 화면을 깨뜨리지 않으므로, 새 코드를 기준 명세에도 넣고 비교한다. 있던 코드가 없어지면 그대로 걸린다.
jq --slurpfile new "$spec" \
  '.components.schemas.ErrorResponse.properties.code.enum
     |= . + ($new[0].components.schemas.ErrorResponse.properties.code.enum - .)' \
  "$tmp/base-original.json" > "$tmp/base.json"

# 이번 변경에서 새로 적은 줄만 허용한다. 병합된 허용 항목이 나중의 같은 변경까지 통과시키지 않게 한다.
awk 'NR == FNR { merged[$0]; next } !($0 in merged) && !/^#/' "$tmp/base-allowed.txt" "$allowed" > "$tmp/allowed.txt"

if ! "$tmp/oasdiff" breaking "$tmp/base.json" "$spec" \
  --severity-levels .github/openapi/severity-levels.txt \
  --err-ignore "$tmp/allowed.txt" --warn-ignore "$tmp/allowed.txt" \
  --allow-external-refs=false --fail-on WARN --format singleline --color never; then
  echo "호환성 비교에 실패했습니다. 의도한 변경이면 docs/openapi.md의 \"의도한 변경 통과시키기\"를 따르세요." >&2
  exit 1
fi
