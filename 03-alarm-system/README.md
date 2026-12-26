# 03-alarm-system

알림 요청을 저장하고 큐에 발행하면, worker 가 꺼내 처리하는 알림 시스템입니다.

```
client ──▶ api ──▶ 큐 ──▶ worker
            │
          MySQL
```

- `Idempotency-Key` 헤더로 같은 알림이 두 번 등록되지 않게 합니다.
- 알림 하나를 채널(`EMAIL`, `SLACK`)별 발송 작업으로 나눠 발행합니다.
- 큐 발행이 실패해도 요청은 저장되고, 스케줄러가 다시 발행합니다.
- worker 는 아직 메시지를 받아 로그만 남깁니다.

## 설계문서
기존의 설계문서는 [설계문서-1.md](docs/설계문서-1.md)에 있습니다.
이번주차에 변경된 설계는 [설계문서-2.md](docs/설계문서-2.md)에 있습니다!
피드백에 대한 러프한 설계 내용은 [피드백분석.md](docs/피드백분석.md)쪽에 있습니다 (혹시나)
이번 과제를 진행하면서 발생한 QnA는 [QnA.md](docs/QnA.md)에 작성하였습니다.


## 준비물

| 항목 | 설명 |
| --- | --- |
| Docker (Compose 포함) | 이것만 있으면 실행됩니다. MySQL 도 함께 뜨고, Java·Gradle 은 컨테이너 안에서 빌드합니다 |
| 포트 | `127.0.0.1:8080`(api), `127.0.0.1:3307`(mysql) 이 비어 있어야 합니다 |
| SQS (선택) | 저장소에 포함되어 있지 않습니다. 큐 URL 과 AWS 키가 있으면 전체 흐름을, 없으면 api 까지만 확인할 수 있습니다 |

SQS 를 쓰려면 양석우에게 큐 URL 과 임시 키(`AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `AWS_SESSION_TOKEN`)를 받습니다. 임시 키는 최대 1시간 동안 유효합니다.

## 실행

`.env` 를 만들고 컨테이너를 띄웁니다. SQS 를 쓰면 띄우기 전에 `.env` 의 `SQS_QUEUE_URL` 과 키 세 줄을 채웁니다.

```bash
cp .env.example .env
docker compose up -d --build --wait
docker compose ps
```

`mysql`, `api`, `worker` 가 모두 떠 있고 `mysql` 과 `api` 가 `healthy` 이면 준비가 끝난 것입니다. 테이블은 `db/schema.sql` 로 자동 생성됩니다.

알림 유형은 처음 한 번 등록합니다.

```bash
docker compose exec -T mysql mysql -ualarm -palarm --default-character-set=utf8mb4 alarm \
  -e "INSERT INTO notification_type (code, description) VALUES ('PAYMENT_COMPLETED', '결제 완료')"
```

## 확인하기

### 1. 알림 등록 (SQS 없이도 됨)

```bash
curl -i -X POST localhost:8080/notifications \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: order-1-paid' \
  -d '{"userId":1,"notificationType":"PAYMENT_COMPLETED","variables":{"amount":10000,"orderId":"ORDER-1234"}}'
```

`HTTP/1.1 202` 와 `notificationId`, 채널별(`EMAIL`, `SLACK`) 발송 작업이 옵니다. 아직 worker 가 상태를 바꾸지 않으므로 `status` 는 계속 `PENDING` 입니다.

### 2. worker 가 받았는지 (SQS 필요)

```bash
docker compose logs worker | grep -E "SQS 폴링|알림 발송 작업 수신"
```

알림 하나에 `알림 발송 작업 수신 delivery_id=...` 가 채널 수만큼 찍힙니다. `SQS 폴링 실패` 가 1초마다 찍히면 키가 만료된 것입니다.

### 3. DB 에서 상태 보기

```bash
docker compose exec -T mysql mysql -ualarm -palarm --table alarm \
  -e "SELECT id, notification_id, notification_channel, publish_status, status, retry_count, next_retry_at FROM notification_delivery"
```

SQS 에 넣었으면 `publish_status` 가 `PUBLISHED`, SQS 없이 실행했다면 `PENDING` 입니다. 시간은 UTC 입니다.

### 나머지 시나리오

`<1번 요청>` 은 위 1번 명령입니다.

| 시나리오 | 방법 | 기대 결과 | SQS 필요 |
| --- | --- | --- | --- |
| 같은 키, 같은 내용 | `<1번 요청>` 을 다시 보냅니다 | `202` 와 같은 `notificationId`, 행이 늘지 않습니다 | 아니요 |
| 같은 키, 다른 내용 | `<1번 요청>` 의 `amount` 를 바꿔 보냅니다 | `422`, 행이 늘지 않습니다 | 아니요 |
| 없는 알림 유형 | `<1번 요청>` 의 키와 `notificationType` 을 바꿔 보냅니다 | `400` | 아니요 |
| 알림 조회 | `curl -i localhost:8080/notifications/1` | `200` | 아니요 |
| 없는 알림 조회 | `curl -i localhost:8080/notifications/999999` | `404` | 아니요 |
| 입력 오류 | `Idempotency-Key` 없음·101자 이상, `userId`·`notificationType`·`variables` 없음 | 모두 `400`, 행이 생기지 않습니다 | 아니요 |
| 같은 키 동시 요청 | 아래 명령 | 모두 `202`, 행 1개 | 아니요 |
| 발행 실패 후 재발행 | SQS 없이 등록하고 40초 뒤 3번 명령을 실행합니다 | 스케줄러가 다시 시도해 `retry_count` 가 늘어 있습니다 | 아니요 |
| 서버 두 대의 스케줄러 | 아래 명령 | 한 대를 멈추면 남은 서버가 Lock 을 이어받습니다 | 아니요 |

같은 키 동시 요청:

```bash
for i in 1 2 3 4 5; do
  curl -s -o /dev/null -w '%{http_code}\n' -X POST localhost:8080/notifications \
    -H 'Content-Type: application/json' -H 'Idempotency-Key: race-1' \
    -d '{"userId":2,"notificationType":"PAYMENT_COMPLETED","variables":{"amount":1}}' &
done; wait
docker compose exec -T mysql mysql -ualarm -palarm --table alarm \
  -e "SELECT COUNT(*) FROM notification WHERE idempotency_key = 'race-1'"
```

서버 두 대의 스케줄러:

```bash
docker compose run -d --name api-2 api
docker compose stop api
sleep 20
docker compose exec -T mysql mysql -ualarm -palarm --table alarm -e "SELECT name, locked_by, locked_at FROM shedlock"
docker ps --filter name=api-2
```

`locked_by` 가 `api-2` 의 컨테이너 ID 와 같으면 됩니다. 확인이 끝나면 원래대로 되돌립니다.

```bash
docker rm -f api-2
docker compose up -d --wait
```

## 정리

```bash
docker compose down -v
```

데이터를 남기려면 `-v` 를 뺍니다.

## API

| 메서드 | 경로 | 응답 |
| --- | --- | --- |
| `POST` | `/notifications` | `202` 등록됨 또는 처리 중, `409` 이미 처리 완료, `422` 같은 키로 다른 내용, `400` 입력 오류 또는 없는 알림 유형 |
| `GET` | `/notifications/{notificationId}` | `200` 있음, `404` 없음 |

## 큐

`NotificationPublisherResolver` 가 `notification.publisher-type` 값에 맞는 `NotificationPublisher` 를 고릅니다. 다른 큐를 쓰려면 api 에 구현체를 추가하고 이 값을 바꿉니다. worker 는 큐에 맞는 수신 코드가 따로 필요합니다.

지금 구현체는 `SQS` 하나입니다. `.env` 에 큐 URL 과 AWS 키를 넣으면 발행하고, 비워 두면 발송 작업이 `PENDING` 으로 남습니다.
