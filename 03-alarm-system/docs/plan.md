# Plan: 알림 시스템 1차

## 설계

- 구조: 한 Gradle 프로젝트 안의 `api`, `worker` 모듈입니다. 공통 모듈은 두지 않습니다. 공유하는 것이 메시지 형식 하나뿐이라 두 서버가 서로 기대지 않게 했습니다.
- SQS: AWS SDK for Java v2 `SqsClient` 를 직접 씁니다. Spring Cloud AWS 호환표에 Boot 4.1.x 가 없고, 설계문서의 폴링 루프를 그대로 보여 주기 위해서입니다.
- 영속 계층: `JdbcClient`, 트랜잭션 없이 SQL 마다 커밋합니다.
- 테이블: `notification(id, idempotency_key UNIQUE utf8mb4_0900_bin, user_id, title, content, status, created_at, queued_at, started_at, completed_at)`. 키 컬럼은 대소문자를 구분하도록 바이너리 콜레이션을 씁니다.
- 등록 흐름: 키로 SELECT → 없으면 INSERT → `DuplicateKeyException` 이면 재조회 → 200/422. 새로 만든 경우에만 SQS 발행 → 성공하면 `queued_at` UPDATE, 실패하면 WARN.
- 재발행: `@Scheduled(fixedDelay = 10_000)` 이 `queued_at IS NULL AND created_at <= NOW() - INTERVAL 30 SECOND` 를 100건까지 다시 발행합니다.
- worker: `SmartLifecycle` 로 단일 폴링 스레드를 띄웁니다. 반복 본문 전체를 try/catch 로 감싸 1초 뒤 다시 시도하고, 종료 때는 진행 중인 폴링을 기다립니다(최대 25초).
- 실행: Docker Compose(mysql, api, worker). AWS 키와 큐 URL 은 `.env` 로 받고, 큐 URL 이 비면 SQS 없이 실행합니다. api 는 healthcheck 로 `up --wait` 를 지원합니다.
- 검증: 입력 검증과 같은 키 동시 요청은 자동 테스트(`./gradlew :api:test`)로, 나머지는 README 의 명령(curl, docker compose logs, mysql, aws cli)으로 확인합니다.

## Phase 1: 기반

- [x] T1: Gradle 멀티모듈 골격, `db/schema.sql`, compose mysql (설계 전반) — verify: `./gradlew build`, `SHOW CREATE TABLE notification`
- [x] T2: SQS 큐 준비. 큐 생성 권한이 없어 기존 `alert-queue` 사용, 수신 대기 20초로 변경 — verify: `get-queue-attributes`, aws cli 로 보내기·받기·지우기
- CHECKPOINT

## Phase 2: worker

- [x] T3: 롱 폴링 루프, 로그, 처리 후 삭제, 종료 대기, 컨테이너 (AC-10, AC-11, AC-12) — verify: 시작 로그, send-message 후 수신 로그, 40초 뒤 큐 `0/0`, `docker compose stop` 시 `SQS 폴링 종료`
- CHECKPOINT

## Phase 3: api

- [x] T4: 등록·조회, 멱등성, 입력 검증, SQS 발행 (AC-1 ~ AC-8) — verify: README 확인 절차와 시나리오 표, 동시 요청 5건
- [x] T5: 재발행 스케줄러 (AC-9) — verify: 잘못된 큐 URL 로 등록 후 재기동, 수동 INSERT 로 30초 조건 양성·음성
- CHECKPOINT

## Phase 4: 통합·문서

- [x] T6: api 컨테이너, compose 통합, README (AC-14, AC-15) — verify: 새 볼륨에서 `up -d --build --wait`, README 명령 그대로 실행
- [x] T7: SQS 없이 실행(큐 URL 이 비면 발행·폴링 생략), `.env` 하나로 키 통합, api healthcheck, README 를 검토자 기준으로 재작성 (AC-8, AC-13, AC-14) — verify: `.env` 없는 새 사본에서 SQS 없음·있음 두 경우 실행
- [x] T8: 제목·내용 앞뒤 공백을 지우고 비교·저장 (AC-2) — verify: 앞뒤 공백만 다르면 200, 가운데 공백이 다르면 422
- CHECKPOINT

## Phase 5: 자동 테스트

- [x] T9: 컨트롤러 입력 검증(`@WebMvcTest`), 같은 키 동시 요청(compose MySQL, 스레드 10개), UNIQUE 위반 뒤 재조회 분기(목) (AC-4, AC-5, AC-6) — verify: `./gradlew :api:test` 13건 통과, 5회 반복 실행
- CHECKPOINT

## Risks

1. SQS 메시지가 중복될 수 있습니다. 발행 후 `queued_at` 기록 전에 api 가 죽거나, 재발행이 정상 발행과 겹치거나, Standard 큐가 두 번 전달할 수 있습니다. → 설계문서가 유실보다 중복을 택했고 1차 worker 는 로그만 남기므로 허용합니다. 중복 처리는 2차입니다.
2. 임시 키는 1시간 뒤 만료됩니다. → 만료되면 api 는 WARN 후 미발행으로 남기고 worker 는 1초마다 다시 시도합니다. 새 키를 `.env` 에 넣고 `up -d --wait` 하면 재발행됩니다.
3. SQS 발행은 성공했는데 `queued_at` 기록이 실패하면 POST 가 500 이 됩니다. → 재발행으로 한 번 더 나가므로 중복은 생겨도 유실은 없습니다.
