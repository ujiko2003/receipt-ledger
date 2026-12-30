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

`.env` 를 열어 값을 채운다. 예: `DB_HOST=localhost`, `DB_PORT=5433`, `DB_NAME=receipt_ledger`, 사용자 이름·비밀번호는 원하는 값.
`RECEIPT_IMAGE_DIR` 에는 영수증 사진 원본을 둘 레포 밖 폴더의 절대 경로를 넣는다 (예: `/Users/<이름>/Desktop/receipt-data/images`, `~` 는 쓸 수 없다).
폴더가 없으면 만든다. 값이 없거나 쓸 수 없는 폴더면 backend 가 시작되지 않는다.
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
테이블은 시작할 때 Flyway 가 `backend/src/main/resources/db/migration` 의 마이그레이션으로 만든다.
확인: `curl localhost:8082/api/health` → `{"status":"ok"}`

### 3. frontend

```sh
cd frontend
npm install
npm run dev
```

http://localhost:5173 을 열면 `backend: ok` 가 보인다. 개발 서버가 `/api` 요청을 `localhost:8082` 으로 넘긴다.

## API

### `POST /api/receipts/extract`

영수증 사진 한 장(multipart 필드 `image`, JPEG·PNG·WebP, 7.5MB 이하)을 받아 Claude로 추출하고, 검증을 통과한 결과를 돌려준다.
영수증은 만들지 않는다. 성공하면 사진 원본(`RECEIPT_IMAGE_DIR`)과 AI 값·모델·토큰 수(추출 기록)를 서버가 보관하고 `extractionId` 를 돌려준다.

| 상태 | 본문 | 경우 |
|---|---|---|
| 200 | `{extractionId, merchant, purchasedDate, totalAmount, category, items, warnings}` | 추출 성공. 읽을 수 없는 필드는 `null` |
| 400 | `{"error":"IMAGE_REQUIRED"}` | `image` 가 없거나 빈 파일 |
| 413 | `{"error":"FILE_TOO_LARGE"}` | 7.5MB 초과 (Claude 이미지 한도가 base64 인코딩 후 10MB 라서) |
| 415 | `{"error":"UNSUPPORTED_MEDIA_TYPE"}` | JPEG·PNG·WebP 가 아님 (파일 내용으로 판별. 아이폰 HEIC 는 JPEG 로 바꿔서 보낸다) |
| 422 | `{"error":"NOT_A_RECEIPT"}` | 영수증이 아닌 사진 |
| 422 | `{"error":"EXTRACTION_FAILED","reason":"..."}` | 응답이 JSON 이 아니거나 검증 실패가 두 번 연속 |
| 502 | `{"error":"CLAUDE_API_ERROR"}` | Claude API 오류·시간 초과 (SDK 재시도 2회 후), API 키 없음 |

### `POST /api/receipts`

사람이 확인·수정한 값(확정값)으로 영수증을 만든다. AI 값은 요청에서 읽지 않고, `extractionId` 의 추출 기록(서버 보관값)을 쓴다.

```json
{
  "extractionId": "추출 응답의 extractionId",
  "merchant": "가게 (비어도 됨)",
  "purchasedDate": "2026-12-20",
  "totalAmount": 9000,
  "category": "CAFE_SNACK",
  "items": [{"name": "아메리카노", "amount": 4500}]
}
```

날짜·총액·분류는 필수이고 규칙은 추출 검증과 같다 (YYYY-MM-DD·미래 날짜 금지(Asia/Seoul), 총액은 0보다 큰 정수, 분류 8개).
`items` 는 없어도 되고, 품목 `name` 은 필수, `amount` 는 정수 또는 `null` (할인 줄이 있어 음수도 받는다).

| 상태 | 본문 | 경우 |
|---|---|---|
| 201 | `{"id": 1}` (`Location: /api/receipts/1`) | 저장 성공 |
| 400 | `{"error":"VALIDATION_FAILED","fieldErrors":{"totalAmount":"0 이하", ...}}` | 필드별 이유. 본문이 JSON 객체가 아니면 `fieldErrors.body` |
| 404 | `{"error":"EXTRACTION_NOT_FOUND"}` | 없는 `extractionId` |
| 409 | `{"error":"ALREADY_SAVED"}` | 같은 추출로 이미 저장함 |

### `GET /api/receipts/{id}`

`{id, confirmed:{merchant, purchasedDate, totalAmount, category, items}, ai:{merchant, purchasedDate, totalAmount, category, model, inputTokens, outputTokens}, createdAt}`.
`inputTokens`·`outputTokens` 는 재시도를 포함한 그 추출의 모든 호출 합계. 없으면 404 `RECEIPT_NOT_FOUND`.

### `GET /api/receipts/{id}/image`

사진 원본 (저장한 형식의 Content-Type). 영수증이 없으면 404 `RECEIPT_NOT_FOUND`, DB 에는 있는데 파일이 없으면 404 `IMAGE_NOT_FOUND`.

### 실제 Claude 로 수동 확인 (Hy)

자동 테스트는 실제 Claude API 를 호출하지 않는다. 실제 호출은 아래처럼 직접 한다. 호출마다 콘솔 크레딧이 쓰인다.

1. Claude Console 에서 API 키를 만들고 `.env` 의 `ANTHROPIC_API_KEY=` 에 넣는다. 모델을 바꾸려면 `CLAUDE_MODEL` 주석을 푼다.
2. DB 와 backend 를 띄운다 (위 1, 2 단계).
3. 레포 밖에 있는 영수증 사진으로 호출한다.

   ```sh
   curl -s -F image=@<레포 밖 경로>/receipt.jpg localhost:8082/api/receipts/extract
   ```

   아이폰 HEIC 사진이면 먼저 바꾼다: `sips -s format jpeg receipt.heic --out receipt.jpg`
4. backend 로그에서 호출 기록을 본다. 시도마다 한 줄이다.

   ```
   Claude 호출 model=... attempt=1 inputTokens=... outputTokens=... elapsedMs=... stopReason=end_turn result=OK
   ```

실제 영수증 사진, 추출 결과, 로그는 개인정보(카드번호 일부, 가게 위치)가 있으므로 레포에 넣거나 커밋하지 않는다.

## 테스트·빌드

```sh
cd backend && ./gradlew test          # Testcontainers 로 PostgreSQL 을 띄우므로 Docker 가 켜져 있어야 한다
cd frontend && npm run typecheck && npm run build
```

PR 과 main push 때 GitHub Actions 가 위 명령을 실행한다 (`.github/workflows/ci.yml`).
