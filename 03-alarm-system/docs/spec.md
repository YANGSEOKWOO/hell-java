# Spec: 알림 시스템 1차

## 요약

`client -> api -> Amazon SQS -> worker` 구조의 알림 시스템 1차 범위를 구현합니다. api 는 알림 등록(POST)과 조회(GET)를 제공하고, `Idempotency-Key` 로 같은 알림의 중복 등록을 막습니다. 등록된 알림은 SQS 에 넣고, worker 는 SQS 에서 받아 로그를 남긴 뒤 지웁니다. 근거 문서는 `docs/설계문서.md` 입니다.

## 결정과 가정

표시: (사용자) 사용자가 정함, (설계) 설계문서에 있음, (기본) 문서에 없어 Claude 가 정하고 사용자가 확인함.

### 서비스

- 즉시성보다 신뢰성을 우선합니다. SQS 발행이 실패해도 등록은 201 로 끝나고 나중에 다시 발행합니다. (설계)
- "알림은 n초 이내" 는 정상일 때 등록 후 5초 이내, SQS 장애가 복구된 뒤에는 40초 이내에 worker 가 받는 것으로 정합니다. 40초는 재발행 조건 30초와 스케줄러 주기 10초를 더한 값입니다. (사용자)
- 중복 발송 방지는 이번 단계에서 "같은 알림 요청의 중복 등록 방지" 를 말합니다. SQS 메시지 중복은 허용합니다. (설계)
- 멱등성 키는 클라이언트가 비즈니스 단위(예: 주문 결제)로 만들어 `Idempotency-Key` 헤더로 보냅니다. (설계)
- 멱등성 키는 만료되지 않습니다. 한 키는 영구히 한 알림을 가리킵니다. (사용자)
- 같은 키로 다시 오면 `user_id`, `title`, `content` 를 비교합니다. `title`, `content` 는 앞뒤 공백을 지운 값으로 비교하고 그 값으로 저장합니다. 가운데 공백이 다르면 다른 내용입니다. (사용자)
- 멱등성 키는 대소문자를 구분합니다. (사용자)
- 같은 키·같은 내용이면 기존 알림의 현재 정보를 200 으로 돌려줍니다. (설계)

### 구현

- 큐는 기존 Standard 큐 `alert-queue`(ap-northeast-2)를 씁니다. `sqs-local` 역할에 큐 생성 권한이 없어서입니다. 수신 대기 시간은 콘솔에서 20초로 바꿨습니다. (사용자)
- SQS 를 저장소에 포함하지 않습니다(LocalStack 금지). 검토자는 저장소 관리자에게 큐 URL 과 1시간짜리 임시 키를 받습니다. 키가 없으면 SQS 없이 실행되고 api 까지만 확인할 수 있습니다. (사용자)
- AWS 키와 큐 URL 은 `.env` 하나로 받습니다. 키는 이미지에 넣지 않습니다. (사용자)
- `queued_at` 은 api 가 SQS 발행 성공 직후 기록합니다. 설계문서 158행과 165행이 다르게 읽히던 부분입니다. (사용자)
- 입력 검증은 DB 제약에 걸려 500 이 날 입력을 400 으로 바꾸는 범위로 합니다. 키 100자, `title` 255자 상한이 그 예입니다. (사용자: Claude 판단에 맡김)
- 응답 시간은 DB(UTC) 값을 시간대 표시 없이 돌려줍니다. (사용자)
- 오류 응답 본문은 Spring 기본 형식을 씁니다. (사용자)
- 경로는 `POST /notifications`, `GET /notifications/{notification_id}`, JSON 필드는 snake_case, 상태 값은 대문자(`PENDING` 등)입니다. (기본)
- SQS 메시지 본문은 `{"notification_id": id}` 하나입니다. worker 가 2차에서 DB 를 다시 읽는다고 가정합니다. (기본)
- 트랜잭션을 걸지 않고 SQL 마다 커밋합니다. 등록은 SQS 발행 전에 커밋되어야 하고, UNIQUE 위반 뒤 재조회가 다른 요청이 넣은 행을 봐야 해서입니다. (기본)
- 재발행 스케줄러는 api 한 대를 가정하고, 한 번에 100건까지 처리합니다. (기본)
- 자동 테스트는 api 의 입력 검증(AC-5, AC-6)과 같은 키 동시 요청(AC-4)만 둡니다. 나머지는 README 명령으로 확인합니다. (사용자)
- 동시 요청 테스트는 compose 의 MySQL(127.0.0.1:3307)에서 돌립니다. UNIQUE 제약으로 막는 동작이라 목으로는 확인할 수 없어서입니다. (사용자)
- worker 폴링 값은 `WaitTimeSeconds` 20, `MaxNumberOfMessages` 10, `VisibilityTimeout` 30 입니다. (설계)

## 범위 밖

- worker 의 상태 전이(`SENDING`, `DONE`, `FAIL`, `UNKNOWN`)와 실제 발송
- worker 의 `notification_id` 기반 중복 처리
- api 여러 대에서의 재발행 중복 실행 방지
- DLQ, 알림 수신 동의(옵트인), 재발행 조회용 인덱스, 멱등성 키 만료

## 인수 조건

### 등록·멱등성

- AC-1: When 새 `Idempotency-Key` 로 `user_id`, `title`, `content` 를 보내면, the api shall `PENDING` 으로 저장하고 201 과 `notification_id`, `created_at`, `status` 를 돌려줍니다.
- AC-2: When 같은 키와 같은 내용(앞뒤 공백 무시)으로 다시 보내면, the api shall 200 과 기존 알림의 현재 정보를 돌려주고 행을 늘리지 않으며 SQS 에도 다시 넣지 않습니다.
- AC-3: If 같은 키로 `user_id`, `title`, `content` 중 하나라도 다른 내용을 보내면, then the api shall 422 를 돌려줍니다.
- AC-4: When 같은 키로 요청 5건이 동시에 오면, the api shall 201 을 한 번, 나머지는 200 을 돌려주고 행은 1개만 남깁니다.
- AC-5: If 헤더가 없거나 비었거나 100자를 넘거나, `user_id`·`title`·`content` 가 없거나, `title` 이 255자를 넘으면, then the api shall 400 을 돌려주고 저장하지 않습니다.

### 조회

- AC-6: When 있는 `notification_id` 로 조회하면, the api shall 200 과 `notification_id`, `created_at`, `status` 를 돌려줍니다. If 없거나 숫자가 아니면, then 404 또는 400 을 돌려줍니다.

### SQS 발행·재발행

- AC-7: When 등록이 커밋되면, the api shall SQS 에 `{"notification_id": id}` 를 넣고 성공하면 `queued_at` 을 기록합니다.
- AC-8: If SQS 발행이 실패하거나 큐 URL 이 없으면, then the api shall 201 을 그대로 돌려주고 `queued_at` 을 비워 둔 채 WARN 로그를 남깁니다.
- AC-9: While `queued_at` 이 비어 있고 만든 지 30초가 지났으면, the api shall 10초마다 다시 발행합니다. 만든 지 30초가 안 된 알림은 건드리지 않습니다.

### worker

- AC-10: When worker 가 시작되면, the worker shall `WaitTimeSeconds` 20, `MaxNumberOfMessages` 10, `VisibilityTimeout` 30 으로 롱 폴링을 시작하고 그 값을 로그로 남깁니다.
- AC-11: When 메시지를 받으면, the worker shall `messageId` 와 본문을 `log.info` 로 남긴 뒤 메시지를 지웁니다.
- AC-12: When 종료 신호를 받으면, the worker shall 진행 중인 폴링을 마치고 25초 안에 내려갑니다.
- AC-13: If 큐 URL 이 없으면, then the worker shall 폴링하지 않고 떠 있습니다.

### 실행

- AC-14: When `.env.example` 을 `.env` 로 복사하고 `docker compose up -d --build --wait` 를 실행하면, the 시스템 shall mysql·api·worker 를 띄우고 api 가 요청을 받을 수 있을 때 명령을 끝냅니다.
- AC-15: When 정상 상태에서 알림을 등록하면, the 시스템 shall 5초 안에 worker 로그에 그 `notification_id` 를 남깁니다. When SQS 장애가 복구되면, the 시스템 shall 40초 안에 미발행 알림을 worker 까지 전달합니다.
