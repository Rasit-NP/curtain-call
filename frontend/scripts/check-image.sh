#!/usr/bin/env bash
# 운영 웹 이미지 확인(결정 0222, frontend/CLAUDE.md '운영 이미지').
# frontend/Dockerfile로 이미지를 만들고 흉내 백엔드와 함께 빈 포트에 띄워 아래를 확인한 뒤, 만든 컨테이너·네트워크·이미지를 모두 내린다.
# - 모든 화면 경로(새로 고침 포함)에 index.html을 주고, 빌드 산출물(/assets, Pretendard 글꼴 조각 포함)과 공연 포스터(/posters)는 파일 그대로 준다(없으면 404)
# - /api 요청을 경로·쿼리·메서드·헤더·본문 그대로 백엔드(기본값 backend:8080)로 넘기고, /api 밖(/actuator)은 넘기지 않는다
# - 보안 헤더 두 가지(값 하나씩), 캐시 헤더, 백엔드가 꺼지면 code 없는 502(화면은 '응답 없음'으로 본다, 결정 0133)
# - 사이트 주소(CURTAINCALL_SITE_ADDRESS)를 주면 HTTPS로 응답하고 HTTP는 HTTPS로 보낸다(로컬은 localhost와 Caddy 내부 인증서로 확인)
# 사람의 개발 환경(8080 백엔드, 5432 DB)은 쓰지 않는다. Docker가 필요하다.
# 사용: frontend/에서 ./scripts/check-image.sh
set -Eeuo pipefail

cd "$(dirname "$0")/.."

run_id="curtain-call-image-check-$$"
image="$run_id"
network="$run_id"
web="$run_id-web"
web_https="$run_id-web-https"
api="$run_id-api"
tmp_dir="$(mktemp -d)"

cleanup() {
  docker rm -f "$web" "$web_https" "$api" >/dev/null 2>&1 || true
  docker network rm "$network" >/dev/null 2>&1 || true
  docker image rm "$image" >/dev/null 2>&1 || true
  rm -rf "$tmp_dir"
}
trap cleanup EXIT
# 확인 중간에 명령이 실패해 멈추면(컨테이너가 응답하지 않음 등) 멈춘 줄과 웹 서버 로그를 남긴다.
on_error() {
  echo "중단: ${BASH_SOURCE[0]}:$1 에서 명령이 실패했습니다. 웹 서버 로그 끝부분:" >&2
  docker logs --tail 30 "$web" >&2 2>&1 || true
}
trap 'on_error $LINENO' ERR

failures=0
pass() { echo "PASS $1"; }
fail() {
  echo "FAIL $1"
  failures=$((failures + 1))
}
# expect_equal <설명> <실제> <기대>
expect_equal() {
  if [[ "$2" == "$3" ]]; then pass "$1"; else fail "$1: 기대 '$3', 실제 '$2'"; fi
}
# expect_contains <설명> <실제> <들어 있어야 할 문자열>
expect_contains() {
  if [[ "$2" == *"$3"* ]]; then pass "$1"; else fail "$1: '$3'이(가) 없음. 실제: $(printf '%s' "$2" | head -c 300)"; fi
}
expect_not_contains() {
  if [[ "$2" != *"$3"* ]]; then pass "$1"; else fail "$1: '$3'이(가) 있으면 안 됨"; fi
}

# 응답 헤더 하나의 값들(같은 이름이 여러 번 오면 줄마다 하나). 이름은 대소문자를 가리지 않는다.
header_values() {
  local name="$1"
  shift
  curl -s -o /dev/null -D - "$@" | tr -d '\r' |
    awk -v name="$(printf '%s' "$name" | tr '[:upper:]' '[:lower:]')" \
      'index(tolower($0), name ":") == 1 { sub(/^[^:]*:[ ]*/, ""); print }'
}

# 컨테이너의 포트가 응답할 때까지 기다린다(최대 30초).
wait_until_up() {
  local url="$1"
  shift
  for _ in $(seq 1 60); do
    if curl -s -o /dev/null "$@" "$url"; then return 0; fi
    sleep 0.5
  done
  echo "응답이 없습니다: $url" >&2
  return 1
}

echo "== Node 판이 루트 .nvmrc와 같은지"
expect_equal "Dockerfile의 Node 판 = .nvmrc" "$(grep -oE '^FROM node:[0-9.]+' Dockerfile | sed 's/^FROM node://')" "$(tr -d '[:space:]' < ../.nvmrc)"
caddy_base="$(grep -oE '^FROM caddy:[^ ]+' Dockerfile | sed 's/^FROM //')"

echo "== 이미지 만들기"
docker build -q -t "$image" . >/dev/null
docker network create "$network" >/dev/null

# 흉내 백엔드: 받은 요청(메서드, 경로·쿼리, Authorization, 본문)을 JSON으로 돌려준다.
# 실제 백엔드(Spring Security)처럼 보안 헤더 두 가지도 보내, 웹 서버가 값을 하나로 남기는지 본다.
cat > "$tmp_dir/Caddyfile" <<'MOCK'
:8080 {
	header X-Content-Type-Options nosniff
	header X-Frame-Options DENY
	respond `{"backend":"mock","method":"{method}","uri":"{uri}","auth":"{header.Authorization}","body":"{http.request.body}"}` 200
}
MOCK
docker create --name "$api" --network "$network" --network-alias backend "$caddy_base" >/dev/null
docker cp "$tmp_dir/Caddyfile" "$api:/etc/caddy/Caddyfile"
docker start "$api" >/dev/null

docker run -d --name "$web" --network "$network" -p 127.0.0.1::80 "$image" >/dev/null
base="http://$(docker port "$web" 80/tcp | head -n 1)"
wait_until_up "$base/"
# 흉내 백엔드도 뜰 때까지 기다린다(웹 서버를 거쳐 200이 오면 준비됨).
for _ in $(seq 1 60); do
  [[ "$(curl -s -o /dev/null -w '%{http_code}' "$base/api/ping")" == 200 ]] && break
  sleep 0.5
done

echo "== 화면 경로(새로 고침 포함)"
for path in / /login /performances/7 /holds/31 /reservations /no-such-page; do
  body="$(curl -s "$base$path")"
  expect_equal "GET $path 상태" "$(curl -s -o /dev/null -w '%{http_code}' "$base$path")" 200
  expect_contains "GET $path 는 index.html" "$body" '<div id="root"></div>'
  expect_contains "GET $path Content-Type" "$(header_values Content-Type "$base$path")" "text/html"
  expect_equal "GET $path Cache-Control" "$(header_values Cache-Control "$base$path")" "no-cache"
done

echo "== 빌드 산출물(/assets)"
asset="$(curl -s "$base/" | grep -oE '/assets/[^"]+\.js' | head -n 1)"
if [[ -z "$asset" ]]; then
  fail "index.html에서 /assets/*.js를 찾지 못함"
else
  expect_equal "GET $asset 상태" "$(curl -s -o /dev/null -w '%{http_code}' "$base$asset")" 200
  expect_contains "GET $asset Content-Type" "$(header_values Content-Type "$base$asset")" "javascript"
  expect_equal "GET $asset Cache-Control" "$(header_values Cache-Control "$base$asset")" "public, max-age=31536000, immutable"
  expect_equal "GET $asset gzip 압축" "$(header_values Content-Encoding -H 'Accept-Encoding: gzip' "$base$asset")" "gzip"
fi
expect_equal "없는 산출물은 404" "$(curl -s -o /dev/null -w '%{http_code}' "$base/assets/no-such-file.js")" 404

echo "== 글꼴(Pretendard 조각, /assets의 woff2)"
css="$(curl -s "$base/" | grep -oE '/assets/[^"]+\.css' | head -n 1)"
font="$(curl -s "$base$css" | grep -oE '/assets/PretendardVariable[^)"]+\.woff2' | head -n 1)"
if [[ -z "$font" ]]; then
  fail "CSS($css)에서 Pretendard woff2를 찾지 못함"
else
  expect_equal "GET $font 상태" "$(curl -s -o /dev/null -w '%{http_code}' "$base$font")" 200
  expect_equal "GET $font Content-Type" "$(header_values Content-Type "$base$font")" "font/woff2"
  expect_equal "GET $font Cache-Control" "$(header_values Cache-Control "$base$font")" "public, max-age=31536000, immutable"
fi

echo "== 공연 포스터(/posters, 결정 0286)"
for path in /posters/small-room-hamlet.svg /posters/attic-seagull.svg /posters/rooftop-three-sisters.svg /posters/basement-midsummer-dream.svg /posters/default.svg; do
  expect_equal "GET $path 상태" "$(curl -s -o /dev/null -w '%{http_code}' "$base$path")" 200
  expect_equal "GET $path Content-Type" "$(header_values Content-Type "$base$path")" "image/svg+xml"
  expect_contains "GET $path 는 SVG" "$(curl -s "$base$path")" '<svg xmlns="http://www.w3.org/2000/svg"'
  expect_equal "GET $path Cache-Control" "$(header_values Cache-Control "$base$path")" "no-cache"
  expect_equal "GET $path nosniff" "$(header_values X-Content-Type-Options "$base$path")" "nosniff"
done
expect_equal "없는 포스터는 index.html로 대체하지 않고 404(화면이 기본 이미지로 바꾼다)" \
  "$(curl -s -o /dev/null -w '%{http_code}' "$base/posters/no-such-poster.svg")" 404

echo "== /api 프록시"
body="$(curl -s "$base/api/performances?from=1")"
expect_contains "GET /api/performances?from=1 을 그대로 넘김" "$body" '"backend":"mock","method":"GET","uri":"/api/performances?from=1"'
body="$(curl -s -X POST -H 'Authorization: Bearer token-1' -H 'Content-Type: application/json' -d '{"seatIds":[101]}' "$base/api/holds")"
expect_contains "POST /api/holds 메서드·경로" "$body" '"method":"POST","uri":"/api/holds"'
expect_contains "POST /api/holds Authorization" "$body" '"auth":"Bearer token-1"'
expect_contains "POST /api/holds 본문" "$body" '"body":"{"seatIds":[101]}"'
body="$(curl -s "$base/actuator/health")"
expect_not_contains "/actuator/health 는 넘기지 않음" "$body" '"backend":"mock"'
expect_contains "/actuator/health 는 화면(index.html)" "$body" '<div id="root"></div>'

echo "== 보안 헤더(값 하나씩)"
for path in / /api/performances; do
  expect_equal "GET $path X-Content-Type-Options" "$(header_values X-Content-Type-Options "$base$path")" "nosniff"
  expect_equal "GET $path X-Frame-Options" "$(header_values X-Frame-Options "$base$path")" "DENY"
done

echo "== 백엔드가 꺼졌을 때"
docker stop "$api" >/dev/null
expect_equal "GET /api/performances 상태" "$(curl -s -o /dev/null -w '%{http_code}' "$base/api/performances")" 502
expect_not_contains "502 본문에 code 없음" "$(curl -s "$base/api/performances")" '"code"'

echo "== 사이트 주소를 주면 HTTPS"
docker run -d --name "$web_https" --network "$network" -e CURTAINCALL_SITE_ADDRESS=localhost \
  -p 127.0.0.1::80 -p 127.0.0.1::443 "$image" >/dev/null
https_port="$(docker port "$web_https" 443/tcp | head -n 1 | sed 's/.*://')"
http_port="$(docker port "$web_https" 80/tcp | head -n 1 | sed 's/.*://')"
https_base="https://localhost:$https_port"
# 내부 인증서라 검증은 건너뛴다(-k). localhost 이름으로 붙어야 사이트 주소와 맞는다.
wait_until_up "$https_base/" -k --resolve "localhost:$https_port:127.0.0.1"
expect_equal "HTTPS GET /performances/7 상태" \
  "$(curl -sk --resolve "localhost:$https_port:127.0.0.1" -o /dev/null -w '%{http_code}' "$https_base/performances/7")" 200
expect_contains "HTTP는 HTTPS로 보냄" \
  "$(curl -s -o /dev/null -w '%{http_code} %{redirect_url}' -H 'Host: localhost' "http://127.0.0.1:$http_port/holds/31")" \
  "308 https://localhost/holds/31"

echo
if [[ "$failures" -gt 0 ]]; then
  echo "실패 ${failures}건"
  exit 1
fi
echo "모두 통과"
