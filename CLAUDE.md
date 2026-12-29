<!-- PM 초안 (2026-12-29). Hy가 receipt-ledger 레포 루트 CLAUDE.md 로 복사. [제안] 은 Hy 확인 전. -->

# receipt-ledger

영수증 사진을 올리면 AI가 금액·날짜·가게·분류를 뽑아 저장하고, 월별 지출 통계를 보여주는 개인용 가계부.
코드는 coder 에이전트가 쓰고 Hy가 리뷰·병합한다 (`~/.claude/agents/coder.md`). 공개 레포다.

## 구조 [제안]
- 한 레포에 두 프로젝트: `backend/` (Java, Spring Boot, JSON API만), `frontend/` (React + TypeScript, Vite)
- DB: PostgreSQL, 로컬은 docker compose [제안]
- 버전: Java 21, Spring Boot 최신 안정판 [제안]

## AI 추출
- Claude API, 기본 모델 `claude-haiku-5-5`. 모델 이름은 설정값으로 두고 코드에 박지 않는다.
- API 키는 환경 변수 `ANTHROPIC_API_KEY` 로만 읽는다. 코드·설정 파일·로그·테스트에 넣지 않는다.
- 호출마다 입력·출력 토큰 수를 기록한다 (비용 추적용).
- LLM 응답은 정해진 JSON 형식으로 받고, 형식·값 검증을 통과한 것만 저장 후보로 쓴다. 검증 실패는 재시도 후 실패로 남긴다.
- 자동 테스트는 실제 Claude API를 호출하지 않는다. 저장된 응답(가짜 응답)으로 테스트한다.
  실제 호출이 필요한 정확도 측정은 별도 명령으로 두고, Hy가 직접 실행한다.

## 이미지와 개인정보 (공개 레포)
- 영수증 원본은 레포 밖 폴더에 저장한다. 경로는 환경 변수 `RECEIPT_IMAGE_DIR`. DB에는 상대 경로만 저장한다.
- 실제 영수증 이미지, 실제 추출 결과, 정답 데이터는 커밋하지 않는다. 카드번호 일부·가게 위치 등 개인정보가 있다.
- 테스트용 이미지가 필요하면 실제 영수증이 아닌 테스트용으로 만든 이미지만 쓰고, 파일 이름에 `sample-` 을 붙인다.
- `.gitignore` 에 이미지 폴더, `.env`, 정확도 측정 결과 폴더를 넣는다.

## 완료 기준 공통
- backend: 전체 테스트 통과 (`./gradlew test`)
- frontend: 타입 검사와 빌드 통과
- CI(GitHub Actions)에서 위 두 가지가 통과해야 PR 리뷰를 요청한다.

## 범위 밖 (1차)
네이티브 앱, 회원가입·여러 사용자, 카드사·은행 연동, 배포.
