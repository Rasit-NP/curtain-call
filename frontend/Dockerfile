# 운영 웹 이미지(결정 0222). 화면을 빌드하고, Caddy가 정적 파일과 /api 프록시를 함께 맡는다(같은 출처, 결정 0220).
# 만들기: frontend/에서 `docker build -t curtain-call-web .`  확인: `./scripts/check-image.sh`
# 베이스 이미지는 판과 다이제스트로 고정한다. 판을 올리면 둘을 함께 바꾼다. Node 판은 루트 .nvmrc와 같게 둔다(check-image.sh가 확인).

FROM node:24.16.0-alpine@sha256:21f403ab171f2dc89bad4dd69d7721bfd15f084ccb46cdd225f31f2bc59b5c9a AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

FROM caddy:2.11.9-alpine@sha256:003a97808e781aa9f7e75cc2f43d34d461099031faf5e20faefb9f61126836f0
COPY Caddyfile /etc/caddy/Caddyfile
# 서버 종류(Issue #143). 스테이징 서버는 운영 Compose가 서버 .env의 값(staging)으로 바꾼다. 확인: scripts/check-image.sh
ENV CURTAINCALL_ENVIRONMENT=production
COPY --from=build /app/dist /srv
