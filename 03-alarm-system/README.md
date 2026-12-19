# 03-alarm-system

알림 요청을 받아 Amazon SQS 에 넣고, worker 가 꺼내 로그를 남기는 알림 시스템의 1차 구현입니다.
설계는 [`docs/설계문서.md`](docs/설계문서.md) 를 따릅니다.

```
client -> api -> Amazon SQS(Standard) -> worker
           |
         MySQL
```

| 구성 | 역할 |
| --- | --- |
| `api/` | 알림 등록(POST)·조회(GET), 멱등성 보장, SQS 발행, 미발행 알림 재발행(10초 주기) |
| `worker/` | 서버 시작 시 SQS 롱 폴링을 시작해 받은 메시지를 `log.info` 로 남기고 지웁니다 |
| `db/schema.sql` | `notification` 테이블. mysql 컨테이너가 빈 볼륨으로 뜰 때 한 번 실행됩니다 |
| `compose.yaml` | mysql, api, worker |

기술 스택은 Java 25, Spring Boot 4.1.3, MySQL 8.4, Gradle, Docker Compose, AWS SDK for Java v2 입니다.

## 사전 준비

- Java 25, Docker, aws cli
- `aws login` 으로 연 `sqs-local` 프로필(리전 `ap-northeast-2`)

## SQS 준비

LocalStack 을 쓰지 않고 실제 AWS 의 SQS 를 씁니다. 아래 명령은 모두 `03-alarm-system/` 에서 실행합니다.

### 사전 조건

- aws cli 와 `aws login` 으로 연 `sqs-local` 프로필(리전 `ap-northeast-2`)이 필요합니다.
- `sqs-local` 역할에는 `alert-queue` 에 대한 `sqs:SendMessage`, `sqs:ReceiveMessage`, `sqs:DeleteMessage`, `sqs:GetQueueUrl`, `sqs:GetQueueAttributes` 권한이 있어야 합니다.

```bash
export AWS_PROFILE=sqs-local
export AWS_REGION=ap-northeast-2
```

### 큐

큐는 이미 만들어 둔 Standard 큐 `alert-queue` 를 씁니다. 속성은 `VisibilityTimeout` 30초, `ReceiveMessageWaitTimeSeconds` 20초입니다.

큐를 새로 만들 권한이 있는 계정이라면 아래 명령으로 같은 큐를 만들 수 있습니다. `sqs-local` 역할에는 이 권한이 없습니다.

```bash
aws sqs create-queue --queue-name alert-queue \
  --attributes VisibilityTimeout=30,ReceiveMessageWaitTimeSeconds=20
```

큐 URL 을 조회해 `.env` 를 만듭니다. `.env` 는 계정 ID 가 들어 있어 커밋하지 않습니다(`.env.example` 참고).

```bash
printf 'AWS_REGION=ap-northeast-2\nSQS_QUEUE_URL=%s\n' \
  "$(aws sqs get-queue-url --queue-name alert-queue --query QueueUrl --output text)" > .env
set -a && . ./.env && set +a
```

큐 속성을 확인합니다. `VisibilityTimeout` 이 `"30"`, `ReceiveMessageWaitTimeSeconds` 가 `"20"` 이어야 합니다.

```bash
aws sqs get-queue-attributes --queue-url "$SQS_QUEUE_URL" \
  --attribute-names VisibilityTimeout ReceiveMessageWaitTimeSeconds
```

### 큐 단독 테스트

worker 를 띄우기 전에 aws cli 만으로 보내기, 받기, 지우기를 확인합니다.

```bash
aws sqs send-message --queue-url "$SQS_QUEUE_URL" --message-body '{"notification_id":0}'
aws sqs receive-message --queue-url "$SQS_QUEUE_URL" --wait-time-seconds 20 --max-number-of-messages 10
aws sqs delete-message --queue-url "$SQS_QUEUE_URL" --receipt-handle "<위 결과의 ReceiptHandle>"
```

큐에 남은 메시지 수를 확인합니다. 지운 뒤에는 두 값이 모두 `"0"` 입니다.

```bash
aws sqs get-queue-attributes --queue-url "$SQS_QUEUE_URL" \
  --attribute-names ApproximateNumberOfMessages ApproximateNumberOfMessagesNotVisible
```

### 임시 키 발급

api 와 worker 는 `sqs-local` 역할의 임시 키만 받습니다. `~/.aws` 를 컨테이너에 마운트하지 않습니다.

```bash
aws configure export-credentials --profile sqs-local --format env-no-export > .env.aws-temp
```

- `.env.aws-temp` 에는 `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `AWS_SESSION_TOKEN`, `AWS_CREDENTIAL_EXPIRATION` 이 들어갑니다.
- 키는 발급 후 1시간 동안 유효합니다. 만료 시각은 `AWS_CREDENTIAL_EXPIRATION` 으로 확인합니다.
- 다시 발급할 때도 덮어쓰기(`>`)를 씁니다. `>>` 로 덧붙이면 만료된 값이 남습니다.
- `aws login` 세션이 끝났다는 오류가 나면 `aws login` 을 다시 실행한 뒤 발급합니다.
- 이 파일은 루트 `.gitignore` 의 `.env.*` 와 `.dockerignore` 의 `.env*` 에 걸려 커밋되지 않고 이미지에도 들어가지 않습니다.

## 실행

`.env` 와 `.env.aws-temp` 를 만든 뒤 세 컨테이너를 띄웁니다.

```bash
docker compose up -d --build --wait
docker compose ps
```

`mysql` 은 `healthy`, `api` 와 `worker` 는 `running` 이어야 합니다.

- api 는 `127.0.0.1:8080`, mysql 은 `127.0.0.1:3307` 에 열립니다.
- 컨테이너에는 `AWS_PROFILE` 을 넘기지 않습니다. 자격 증명은 `.env.aws-temp` 의 임시 키, 리전과 큐 URL 은 `.env` 의 값을 씁니다.
- 테이블은 빈 볼륨으로 처음 뜰 때만 만들어집니다. 처음부터 다시 하려면 `docker compose down -v` 를 먼저 실행합니다.

## 검증

아래 명령은 `03-alarm-system/` 에서 실행합니다. aws cli 명령에 쓰도록 `.env` 를 불러옵니다.

```bash
set -a && . ./.env && set +a
export AWS_PROFILE=sqs-local
```

DB 는 아래 명령으로 봅니다. 이하 `SQL` 이라고 부릅니다.

```bash
docker compose exec mysql mysql -ualarm -palarm alarm \
  -e "SELECT id, idempotency_key, status, created_at, queued_at FROM notification ORDER BY id"
```

시간은 UTC 로 저장되고 응답됩니다.

### 1. 알림 등록: 201

```bash
curl -i -X POST localhost:8080/notifications \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: order-1-paid' \
  -d '{"user_id":1,"title":"결제 완료","content":"주문 1 결제가 완료되었습니다."}'
```

- 응답은 `HTTP/1.1 201` 과 `{"notification_id":1,"created_at":"...","status":"PENDING"}` 입니다.
- `SQL` 결과에서 이 행의 `queued_at` 이 채워져 있습니다. SQS 에 넣은 시각입니다.
- `docker compose logs worker` 에 `알림 메시지 수신 messageId=... body={"notification_id":1}` 가 찍힙니다.

### 2. 같은 키, 같은 내용: 200

1번 명령을 그대로 다시 보냅니다. `HTTP/1.1 200` 과 1번과 같은 `notification_id`, `created_at` 이 옵니다. 행은 늘지 않고 SQS 에도 다시 넣지 않습니다.

### 3. 같은 키, 다른 내용: 422

```bash
curl -i -X POST localhost:8080/notifications \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: order-1-paid' \
  -d '{"user_id":1,"title":"결제 취소","content":"주문 1 결제가 완료되었습니다."}'
```

`HTTP/1.1 422` 가 오고 행은 늘지 않습니다.

### 4. 입력 검증: 400

DB 제약에 걸려 500 이 날 입력을 400 으로 막습니다. 아래 명령은 모두 `400` 을 출력하고 행을 만들지 않습니다.

```bash
P=localhost:8080/notifications; J='Content-Type: application/json'; B='{"user_id":1,"title":"t","content":"c"}'
curl -s -o /dev/null -w '%{http_code}\n' -X POST $P -H "$J" -d "$B"                                   # 헤더 없음
curl -s -o /dev/null -w '%{http_code}\n' -X POST $P -H "$J" -H 'Idempotency-Key;' -d "$B"             # 빈 헤더
curl -s -o /dev/null -w '%{http_code}\n' -X POST $P -H "$J" -H "Idempotency-Key: $(printf 'k%.0s' {1..101})" -d "$B"   # 101자
curl -s -o /dev/null -w '%{http_code}\n' -X POST $P -H "$J" -H 'Idempotency-Key: v-4' -d '{"user_id":1,"content":"c"}' # title 없음
curl -s -o /dev/null -w '%{http_code}\n' -X POST $P -H "$J" -H 'Idempotency-Key: v-5' \
  -d "{\"user_id\":1,\"title\":\"$(printf 't%.0s' {1..256})\",\"content\":\"c\"}"                     # title 256자
curl -s -o /dev/null -w '%{http_code}\n' $P/abc                                                     # 숫자가 아닌 id
```

`Idempotency-Key` 는 100자, `title` 은 255자까지 받습니다. 테이블 컬럼 길이와 같습니다.

### 5. 알림 조회: 200, 404

```bash
curl -i localhost:8080/notifications/1        # 200, notification_id·created_at·status
curl -i localhost:8080/notifications/999999   # 404
```

### 6. 같은 키 동시 요청

```bash
for i in 1 2 3 4 5; do
  curl -s -o /dev/null -w '%{http_code}\n' -X POST localhost:8080/notifications \
    -H 'Content-Type: application/json' -H 'Idempotency-Key: race-1' \
    -d '{"user_id":2,"title":"t","content":"c"}' &
done; wait
docker compose exec mysql mysql -ualarm -palarm alarm \
  -e "SELECT COUNT(*) FROM notification WHERE idempotency_key='race-1'"
```

`201` 이 정확히 한 번, 나머지는 `200` 이고 행은 1개입니다. 먼저 조회했을 때 없어서 함께 INSERT 한 요청은 UNIQUE 위반 뒤 다시 조회해 200 을 돌려줍니다.

### 7. SQS 발행 실패와 재발행

DB 저장 뒤 SQS 발행이 실패해도 201 을 돌려주고, 10초마다 도는 스케줄러가 만든 지 30초가 지난 미발행 알림을 다시 보냅니다.

없는 큐 URL 로 api 를 다시 띄우고 알림을 등록합니다.

```bash
SQS_QUEUE_URL=https://sqs.$AWS_REGION.amazonaws.com/000000000000/not-exist docker compose up -d api
sleep 5   # 컨테이너가 뜬 뒤 Spring 이 요청을 받을 때까지 기다립니다
curl -s -o /dev/null -w '%{http_code}\n' -X POST localhost:8080/notifications \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: fail-1' \
  -d '{"user_id":5,"title":"t","content":"c"}'
```

- `201` 이 옵니다.
- `SQL` 에서 `fail-1` 의 `queued_at` 이 `NULL` 입니다.
- `docker compose logs api` 에 `SQS 발행 실패 notification_id=<id>` WARN 이 남습니다.

원래 `.env` 값으로 api 를 다시 띄우고 40초 기다립니다.

```bash
docker compose up -d api
sleep 40
docker compose logs api | grep 재발행
docker compose logs worker | grep '알림 메시지 수신'
```

- `fail-1` 의 `queued_at` 이 채워집니다.
- api 로그에 `재발행 notification_id=<id>` 가 남습니다.
- worker 로그에 `body={"notification_id":<id>}` 가 찍힙니다.

30초 조건은 DB 에 직접 넣은 행으로 확인합니다. 키가 고정되어 있으므로 다시 할 때는 `docker compose down -v` 후 `docker compose up -d --build --wait` 부터 합니다.

```bash
docker compose exec mysql mysql -ualarm -palarm alarm -e "INSERT INTO notification (idempotency_key, user_id, title, content, status, created_at, queued_at, started_at, completed_at) VALUES ('manual-old', 3, 't', 'c', 'PENDING', NOW() - INTERVAL 1 MINUTE, NULL, NULL, NULL)"
docker compose exec mysql mysql -ualarm -palarm alarm -e "INSERT INTO notification (idempotency_key, user_id, title, content, status, created_at, queued_at, started_at, completed_at) VALUES ('manual-new', 3, 't', 'c', 'PENDING', NOW(), NULL, NULL, NULL)"
```

- 15초 뒤 `SQL`: `manual-old` 는 `queued_at` 이 채워지고, `manual-new` 는 아직 `NULL` 입니다.
- 45초 뒤 `SQL`: `manual-new` 도 채워집니다.

### 8. worker 수신과 삭제

```bash
docker compose logs worker | grep -E "SQS 폴링 시작|알림 메시지 수신"
```

- 시작 로그는 `SQS 폴링 시작 waitTimeSeconds=20 maxNumberOfMessages=10 visibilityTimeout=30` 입니다.
- 수신 로그는 `알림 메시지 수신 messageId=... body={"notification_id":<id>}` 입니다.

마지막 수신 로그에서 40초가 지난 뒤 큐를 봅니다.

```bash
aws sqs get-queue-attributes --queue-url "$SQS_QUEUE_URL" \
  --attribute-names ApproximateNumberOfMessages ApproximateNumberOfMessagesNotVisible
```

두 값이 모두 `"0"` 이고, 같은 `messageId` 가 두 번 찍힌 수신 로그가 없어야 합니다. 처리 뒤 지우지 않았다면 30초 뒤 같은 메시지가 다시 들어옵니다.

## 임시 키가 만료되었을 때

키가 만료되면 api 는 `SQS 발행 실패` WARN 을 남기고 알림을 미발행 상태로 둡니다(응답은 그대로 201). worker 는 `SQS 폴링 실패` 를 남기고 1초마다 다시 시도합니다.

```bash
aws login                      # 로그인 세션도 끝났을 때만
aws configure export-credentials --profile sqs-local --format env-no-export > .env.aws-temp
docker compose up -d
```

`docker compose up -d` 는 `.env.aws-temp` 내용이 바뀌었으면 api 와 worker 를 다시 만듭니다. 역할 세션이 아직 유효할 때 다시 받으면 같은 키가 나와 다시 만들지 않습니다. 다시 뜬 api 의 스케줄러가 그동안 쌓인 미발행 알림을 보냅니다.

## 1차 범위 밖

- worker 의 상태 전이(`SENDING`, `DONE`, `FAIL`, `UNKNOWN`)와 실제 발송
- worker 의 `notification_id` 기반 중복 처리. 재발행, Standard 큐의 최소 1회 전달, 삭제 실패로 같은 메시지가 두 번 올 수 있습니다
- api 를 여러 대 띄울 때 재발행 스케줄러의 중복 실행
- DLQ, 옵트인, 재발행 조회용 인덱스

## 정리

```bash
docker compose down -v
```

`alert-queue` 는 이 과제 전에 만들어 둔 큐이므로 지우지 않습니다. 직접 만든 큐를 지울 때만 `aws sqs delete-queue --queue-url "$SQS_QUEUE_URL"` 를 씁니다.
