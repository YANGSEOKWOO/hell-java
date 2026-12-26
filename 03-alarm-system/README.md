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

## 실행

Docker 가 필요합니다.

```bash
cp .env.example .env
docker compose up -d --build --wait
```

알림 유형은 미리 등록해 둡니다.

```bash
docker compose exec mysql mysql -ualarm -palarm --default-character-set=utf8mb4 alarm \
  -e "INSERT INTO notification_type (code, description) VALUES ('PAYMENT_COMPLETED', '결제 완료')"
```

```bash
curl -i -X POST localhost:8080/notifications \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: order-1-paid' \
  -d '{"userId":1,"notificationType":"PAYMENT_COMPLETED","variables":{"amount":10000,"orderId":"ORDER-1234"}}'
```

테스트는 `./gradlew :api:test` 로 실행합니다. DB 나 큐는 필요 없습니다.

## API

| 메서드 | 경로 | 응답 |
| --- | --- | --- |
| `POST` | `/notifications` | `202` 등록됨 또는 처리 중, `409` 이미 처리 완료, `422` 같은 키로 다른 내용, `400` 입력 오류 또는 없는 알림 유형 |
| `GET` | `/notifications/{notificationId}` | `200` 있음, `404` 없음 |

## 큐

`NotificationPublisherResolver` 가 `notification.publisher-type` 값에 맞는 `NotificationPublisher` 를 고릅니다. 다른 큐를 쓰려면 api 에 구현체를 추가하고 이 값을 바꿉니다. worker 는 큐에 맞는 수신 코드가 따로 필요합니다.

지금 구현체는 `SQS` 하나입니다. `.env` 에 큐 URL 과 AWS 키를 넣으면 발행하고, 비워 두면 발송 작업이 `PENDING` 으로 남습니다.
