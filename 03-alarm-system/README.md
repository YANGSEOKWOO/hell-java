# 03-alarm-system

알림 요청을 받아 DB 에 저장하고 Amazon SQS 에 넣으면, worker 가 꺼내 로그를 남기는 알림 시스템의 1차 구현입니다.

```
client ──POST/GET──▶ api ──SendMessage──▶ Amazon SQS(Standard) ──ReceiveMessage──▶ worker ──▶ log.info
                      │
                    MySQL (알림 상태의 진실 원천)
```

- 같은 알림이 두 번 등록되지 않도록 `Idempotency-Key` 헤더로 멱등성을 보장합니다.
- 즉시성보다 신뢰성을 우선합니다. SQS 발행이 실패해도 등록은 성공(201)으로 끝나고, 10초마다 도는 스케줄러가 다시 발행합니다.
- 이번 단계의 worker 는 메시지를 받아 `log.info` 로 남기고 지우는 것까지만 합니다.

설계 배경은 [`docs/설계문서.md`](docs/설계문서.md), 결정과 가정·인수 조건은 [`docs/spec.md`](docs/spec.md), 구현 계획은 [`docs/plan.md`](docs/plan.md) 에 있습니다.

## 준비물

| 항목 | 설명 |
| --- | --- |
| Docker (Compose 포함) | 이것만 있으면 실행됩니다. Java·Gradle 은 컨테이너 안에서 빌드하므로 설치하지 않아도 됩니다 |
| 포트 | `127.0.0.1:8080`(api), `127.0.0.1:3307`(mysql) 이 비어 있어야 합니다 |
| SQS (선택) | **SQS 는 저장소에 포함되어 있지 않습니다(LocalStack 도 쓰지 않습니다).** 큐 URL 과 AWS 키가 있으면 전체 흐름을, 없으면 api 까지만 확인할 수 있습니다 |

### SQS 를 쓰려면

양석우에게 큐 URL 과 임시 키(`AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `AWS_SESSION_TOKEN`)를 받습니다. 임시 키는 함께 전달된 `AWS_CREDENTIAL_EXPIRATION` 시각(최대 1시간 뒤)까지만 유효합니다.

## 실행

`03-alarm-system/` 에서 `.env` 를 만들고 컨테이너를 띄웁니다.

```bash
cp .env.example .env
# SQS 를 쓰면 .env 의 SQS_QUEUE_URL 과 키 세 줄을 채웁니다. 쓰지 않으면 그대로 둡니다.
docker compose up -d --build --wait
docker compose ps
```

`mysql`, `api`, `worker` 세 컨테이너가 `running` 이고, `mysql` 과 `api` 가 `healthy` 이면 준비가 끝난 것입니다. `--wait` 는 api 가 요청을 받을 수 있을 때까지 기다립니다.

`.env` 는 커밋되지 않습니다(루트 `.gitignore`). 키는 이미지에 들어가지 않고 실행할 때 환경 변수로만 넘어갑니다.

| `.env` 항목 | 설명 |
| --- | --- |
| `AWS_REGION` | 큐가 있는 리전. 기본값 `ap-northeast-2` |
| `SQS_QUEUE_URL` | 비어 있으면 SQS 없이 실행합니다. api 는 발행하지 않고 worker 는 폴링하지 않습니다 |
| `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `AWS_SESSION_TOKEN` | 관리자에게 받은 임시 키 |

## 확인하기

모든 명령은 `03-alarm-system/` 에서 실행합니다.

### 1. 알림 등록 (SQS 없이도 됨)

```bash
curl -i -X POST localhost:8080/notifications \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: order-1-paid' \
  -d '{"user_id":1,"title":"결제 완료","content":"주문 1 결제가 완료되었습니다."}'
```

`HTTP/1.1 201` 과 `{"notification_id":1,"created_at":"...","status":"PENDING"}` 이 옵니다.

1차에서는 worker 가 상태를 바꾸지 않으므로 `status` 는 worker 가 받은 뒤에도 계속 `PENDING` 입니다. 전달 여부는 2번의 worker 로그와 3번의 `queued_at` 으로 확인합니다.

### 2. worker 가 받았는지 (SQS 필요)

다른 터미널에서 worker 로그를 띄워 두고 1번 요청을 보내면 바로 확인할 수 있습니다.

```bash
docker compose logs -f worker | grep --line-buffered -E "SQS 폴링|알림 메시지 수신"
```

```
SQS 폴링 시작 waitTimeSeconds=20 maxNumberOfMessages=10 visibilityTimeout=30
알림 메시지 수신 messageId=... body={"notification_id":1}
```

SQS 없이 실행했다면 대신 `SQS_QUEUE_URL 이 없어 SQS 폴링을 시작하지 않습니다` 가 찍힙니다. `SQS 폴링 실패` 가 1초마다 찍히면 키가 만료된 것입니다(아래 문제 해결 참고).

### 3. DB 에서 상태 보기

```bash
docker compose exec mysql mysql -ualarm -palarm alarm \
  -e "SELECT id, idempotency_key, status, created_at, queued_at FROM notification ORDER BY id"
```

`queued_at` 은 api 가 SQS 에 넣은 시각입니다. SQS 없이 실행했다면 `NULL` 입니다. 시간은 UTC 입니다.

### 나머지 시나리오

`<1번 요청>` 은 위 1번 명령입니다.

| 시나리오 | 방법 | 기대 결과 | SQS 필요 |
| --- | --- | --- | --- |
| 같은 키, 같은 내용 | `<1번 요청>` 을 다시 보냅니다 | `200` 과 같은 `notification_id`. 행이 늘지 않고 SQS 에도 다시 넣지 않습니다 | 아니요 |
| 같은 키, 다른 내용 | `<1번 요청>` 의 `title` 을 바꿔 보냅니다 | `422`, 행이 늘지 않습니다 | 아니요 |
| 알림 조회 | `curl -i localhost:8080/notifications/1` | `200` 과 `notification_id`, `created_at`, `status` | 아니요 |
| 없는 알림 조회 | `curl -i localhost:8080/notifications/999999` | `404` | 아니요 |
| 입력 오류 | `Idempotency-Key` 헤더 없음·빈 값·101자 이상, `user_id`·`title`·`content` 없음, `title` 256자 이상, `GET /notifications/abc` | 모두 `400`, 행이 생기지 않습니다 | 아니요 |
| 같은 키 동시 요청 | 아래 명령 | `201` 한 번, 나머지 `200`, 행 1개 | 아니요 |
| SQS 발행 실패 후 재발행 | 아래 명령 | 등록은 `201`, 키를 넣고 다시 띄우면 40초 안에 worker 가 받습니다 | 예 |
| 처리 후 삭제 | 마지막 수신 로그 40초 뒤 큐 조회 | `ApproximateNumberOfMessages`, `ApproximateNumberOfMessagesNotVisible` 모두 `"0"` | 예 |

같은 키 동시 요청:

```bash
for i in 1 2 3 4 5; do
  curl -s -o /dev/null -w '%{http_code}\n' -X POST localhost:8080/notifications \
    -H 'Content-Type: application/json' -H 'Idempotency-Key: race-1' \
    -d '{"user_id":2,"title":"t","content":"c"}' &
done; wait
```

SQS 발행 실패 후 재발행은 SQS 없이 등록한 알림이 나중에 발행되는 것으로 확인합니다.

```bash
# 1) .env 의 SQS_QUEUE_URL 을 비우고 다시 띄운 뒤 알림을 등록합니다 -> 201, queued_at NULL
docker compose up -d --wait
curl -s -w '\n' -X POST localhost:8080/notifications -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: retry-1' -d '{"user_id":3,"title":"t","content":"c"}'
# 2) .env 에 큐 URL 을 다시 넣고 띄웁니다. 40초 뒤 로그를 봅니다
docker compose up -d --wait
sleep 40
docker compose logs api | grep "재발행 notification_id"
docker compose logs worker | grep "알림 메시지 수신"
```

처리 후 삭제 확인(aws cli 가 있을 때):

```bash
aws sqs get-queue-attributes --queue-url "<큐 URL>" \
  --attribute-names ApproximateNumberOfMessages ApproximateNumberOfMessagesNotVisible
```

### 자동 테스트

입력 검증과 같은 키 동시 요청은 자동 테스트로도 확인합니다. JDK 25 가 필요하고, 동시 요청 테스트가 compose 의 MySQL 을 쓰므로 MySQL 을 먼저 띄웁니다.

```bash
docker compose up -d --wait mysql
./gradlew :api:test
```

| 테스트 | 확인하는 것 | MySQL 필요 |
| --- | --- | --- |
| `NotificationControllerTest` | 위 표의 입력 오류가 모두 `400` 이고 서비스까지 가지 않음. 헤더 100자, `title` 255자는 통과 | 아니요 |
| `NotificationConcurrencyTest` | 같은 키로 스레드 10개가 동시에 등록하면 새로 등록은 1건, 나머지 9건은 기존 알림, 행 1개 | 예 |
| `NotificationServiceTest` | INSERT 가 UNIQUE 위반으로 실패한 뒤 다시 조회해 같은 내용이면 기존 알림(200), 다르면 `422` | 아니요 |

- 동시 요청 테스트는 매번 `race-<UUID>` 키로 행을 하나 남기고 지우지 않습니다.
- api 컨테이너가 SQS 를 쓰는 상태로 떠 있으면, 이 행은 30초 뒤 재발행되어 worker 로그에 한 번 찍힙니다.

## API

| 메서드 | 경로 | 요청 | 응답 |
| --- | --- | --- | --- |
| `POST` | `/notifications` | 헤더 `Idempotency-Key`(1~100자), 본문 `{"user_id": 숫자, "title": 1~255자, "content": 문자열}` | `201` 새로 등록, `200` 같은 키·같은 내용(기존 알림), `422` 같은 키·다른 내용, `400` 입력 오류 |
| `GET` | `/notifications/{notification_id}` | 없음 | `200` 있음, `404` 없음 |

두 API 의 응답 본문은 `{"notification_id": 1, "created_at": "2026-12-20T03:00:00", "status": "PENDING"}` 입니다.

## 동작 방식

### 등록 흐름

1. `Idempotency-Key` 로 기존 알림을 찾습니다. 있으면 `user_id`, `title`, `content` 가 모두 같을 때 200, 하나라도 다르면 422 입니다. `title`, `content` 는 앞뒤 공백을 지운 값으로 비교하고 저장합니다. 키는 대소문자를 구분하고 만료되지 않습니다.
2. 없으면 `PENDING` 으로 저장합니다. 같은 키로 동시에 들어와 UNIQUE 제약에 걸리면 다시 조회해 1번처럼 판단합니다.
3. 저장이 커밋된 뒤 SQS 에 `{"notification_id": id}` 를 넣고, 성공하면 `queued_at` 을 기록합니다.
4. SQS 발행이 실패해도 201 을 돌려줍니다. 알림은 DB 에 남아 있고 `queued_at` 이 비어 있으므로 스케줄러가 다시 보냅니다.

### 재발행

api 의 스케줄러가 10초마다 `queued_at` 이 비어 있고 만든 지 30초가 지난 알림을 다시 발행합니다. 30초를 두는 이유는 방금 등록되어 정상 발행 중인 알림을 건드리지 않기 위해서입니다.

그래서 worker 가 알림을 받기까지 정상일 때는 5초 이내, SQS 장애가 복구된 뒤에는 40초 이내(30초 + 10초)를 목표로 합니다.

### worker

- 시작하면 롱 폴링을 반복합니다. 한 번에 최대 10개를 20초까지 기다려 받습니다.
- 받은 메시지는 30초 동안 다른 소비자에게 보이지 않습니다.
- 메시지를 로그로 남긴 뒤 지웁니다. 지우기 전에 worker 가 죽으면 30초 뒤 다시 받습니다.
- 종료 신호를 받으면 진행 중인 폴링이 끝날 때까지(최대 25초) 기다렸다가 내려갑니다.

### 알려진 한계 (1차 범위)

- **중복 메시지가 생길 수 있습니다.** 유실보다 중복을 택했기 때문입니다. 발행 직후 `queued_at` 을 기록하기 전에 api 가 죽거나, 재발행이 정상 발행과 겹치거나, Standard 큐가 같은 메시지를 두 번 전달할 수 있습니다. worker 의 중복 처리는 2차 범위입니다.
- worker 는 알림 상태(`SENDING`, `DONE`, `FAIL`, `UNKNOWN`)를 바꾸지 않고 실제로 발송하지도 않습니다.
- 재발행 스케줄러는 api 를 한 대만 띄운다고 가정합니다.

## 문제 해결

| 증상 | 원인과 해결 |
| --- | --- |
| api 로그에 `SQS 발행 실패`, worker 로그에 `SQS 폴링 실패` | 키가 만료되었거나 잘못되었습니다. 새 키를 `.env` 에 넣고 `docker compose up -d --wait` 를 실행하면 컨테이너가 다시 만들어집니다. 그동안 등록된 알림은 재발행됩니다 |
| `.env` 를 고쳤는데 반영되지 않음 | 셸에 같은 이름의 환경 변수(`AWS_ACCESS_KEY_ID` 등)가 있으면 `.env` 보다 먼저 쓰입니다. `env \| grep AWS_` 로 확인합니다 |
| `port is already allocated` | 8080 또는 3307 을 다른 프로그램이 쓰고 있습니다 |
| 테이블이 없음, 처음부터 다시 하고 싶음 | `docker compose down -v` 로 볼륨까지 지운 뒤 다시 띄웁니다. 테이블은 빈 볼륨으로 처음 뜰 때 만들어집니다 |

## 저장소 관리자용: 임시 키 전달

`sqs-local` 프로필(`base` 프로필의 `aws login` 세션으로 `LocalSqsRole-swyang` 역할을 맡는 프로필)로 `.env` 내용을 만들어 검토자에게 전달합니다.

```bash
aws login --profile base   # 로그인 세션이 끝났을 때만. 그냥 aws login 은 default 프로필을 써서 실패합니다
{ printf 'AWS_REGION=ap-northeast-2\nSQS_QUEUE_URL=%s\n' \
    "$(aws sqs get-queue-url --profile sqs-local --queue-name alert-queue --query QueueUrl --output text)"
  aws configure export-credentials --profile sqs-local --format env-no-export
} > .env
grep AWS_CREDENTIAL_EXPIRATION .env   # 전달 전에 남은 시간을 확인합니다(UTC)
```

- 역할 키는 처음 발급된 뒤 1시간 동안 유효합니다. AWS CLI 는 이 키를 `~/.aws/cli/cache/` 에 두고, 만료 약 15분 전까지는 다시 실행해도 같은 키를 내줍니다. 그래서 방금 만든 `.env` 라도 남은 시간이 15분 정도일 수 있습니다.
- 남은 시간이 짧으면 검토자에게 만료 시각을 함께 알리거나, 만료 15분 전 이후에 다시 실행해 새 키를 받습니다.
- 역할 권한은 `alert-queue` 한 개에만 걸려 있습니다.

## 정리

```bash
docker compose down -v
```
