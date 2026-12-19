# 03-alarm-system

알림 요청을 받아 Amazon SQS 에 넣고, worker 가 꺼내 로그를 남기는 알림 시스템의 1차 구현입니다.
설계는 [`docs/설계문서.md`](docs/설계문서.md) 를 따릅니다.

```
client -> api -> Amazon SQS(Standard) -> worker
           |
         MySQL
```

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

## 정리

```bash
docker compose down -v
```

`alert-queue` 는 이 과제 전에 만들어 둔 큐이므로 지우지 않습니다. 직접 만든 큐를 지울 때만 `aws sqs delete-queue --queue-url "$SQS_QUEUE_URL"` 를 씁니다.
