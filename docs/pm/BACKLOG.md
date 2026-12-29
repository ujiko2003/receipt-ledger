# BACKLOG

> 단계별 작업과 완료 조건(DoD). GitHub 이슈로 등록한 항목은 번호를 적는다.
> 마지막 갱신: 2026-12-29

## R1 — 뼈대 + 추출 API

### R1-1. 프로젝트 뼈대와 CI (이슈 #1, 미등록)
- [ ] backend: Spring Boot 앱, `GET /api/health` → 200 `{"status":"ok"}`, 테스트 있음
- [ ] frontend: Vite + React + TS, 첫 화면이 `/api/health` 결과 표시 (개발 서버 프록시)
- [ ] `docker compose up` 으로 PostgreSQL, backend 연결해 시작. 접속 정보는 환경 변수
- [ ] GitHub Actions: PR·main push 에서 backend 테스트, frontend 타입 검사·빌드
- [ ] `.gitignore`(이미지 폴더, `.env`, 빌드 산출물, 정확도 결과), `.env.example`(이름만)
- [ ] README: 로컬 실행 순서 (DB → backend → frontend)

### R1-2. 추출 API (미작성)
- 이미지 업로드 → Claude(Haiku 5.5) 호출 → 정해진 JSON(금액, 날짜, 가게, 품목) → 형식·값 검증, 실패 시 재시도 후 실패 응답
- 호출마다 토큰 수 기록. 자동 테스트는 저장된 가짜 응답만 사용

### R1-3. 정확도 기준값 (미작성)
- Hy가 정답을 적은 실제 영수증 N장(커밋 안 함)으로 필드별 일치율을 재는 명령. 첫 결과를 '전' 기준값으로 기록

## R2 — 저장·화면 (미작성)
## R3 — 통계 (미작성)
