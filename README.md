# receipt-ledger

영수증 사진을 올리면 AI가 금액·날짜·가게·분류를 뽑아 저장하고, 월별 지출 통계를 보여주는 개인용 가계부.

- `backend/` — Java 21, Spring Boot 4.2.1, JSON API
- `frontend/` — React + TypeScript, Vite
- DB — PostgreSQL 19 (로컬은 docker compose)

## 로컬 실행

필요한 것: Java 21, Node 26 이상, Docker.

### 0. 환경 변수

```sh
cp .env.example .env
```

`.env` 를 열어 값을 채운다. 예: `DB_HOST=localhost`, `DB_PORT=5432`, `DB_NAME=receipt_ledger`, 사용자 이름·비밀번호는 원하는 값.
docker compose 와 backend 가 같은 `.env` 를 읽는다. `.env` 는 커밋하지 않는다.

### 1. DB

```sh
docker compose up -d
```

### 2. backend

```sh
cd backend
./gradlew bootRun
```

시작 로그에 `DB 연결 확인: PostgreSQL ...` 이 보이면 DB 에 연결된 것이다. DB 에 연결할 수 없으면 앱이 시작되지 않는다.
확인: `curl localhost:8080/api/health` → `{"status":"ok"}`

### 3. frontend

```sh
cd frontend
npm install
npm run dev
```

http://localhost:5173 을 열면 `backend: ok` 가 보인다. 개발 서버가 `/api` 요청을 `localhost:8080` 으로 넘긴다.

## 테스트·빌드

```sh
cd backend && ./gradlew test          # Testcontainers 로 PostgreSQL 을 띄우므로 Docker 가 켜져 있어야 한다
cd frontend && npm run typecheck && npm run build
```

PR 과 main push 때 GitHub Actions 가 위 명령을 실행한다 (`.github/workflows/ci.yml`).
