# API 명세

실험용 Spring Boot 앱(`application/`)이 제공하는 HTTP API예요.

- Base URL: `http://localhost:8080`
- 요청·응답 형식: `application/json` (`/records/ping` 제외)
- 인증: 없음

## 목록

| 메서드 | 경로 | 설명 | DB 접근 |
| --- | --- | --- | --- |
| `POST` | `/records` | 레코드 생성 | INSERT 1회 |
| `GET` | `/records/{id}` | 레코드 단건 조회 (PK) | SELECT 1회 |
| `GET` | `/records/ping` | 앱 자체 처리량 기준선 | 없음 |
| `GET` | `/actuator/health` 외 | 헬스체크·메트릭 | 없음 |

## 공통: ID 형식

DB에는 `BIGINT`로 저장하고, API에서는 **TSID 문자열 13자**로 주고받아요.
예: `0K3QYH1N6A8ZP`. 변환은 `Tsid.from(...)`이 맡아요.

## Record 객체

| 필드 | 타입 | 제약 |
| --- | --- | --- |
| `id` | string | TSID 13자. 서버가 생성 |
| `title` | string | 필수, 공백 불가, 최대 100자 |
| `content` | string | 필수, 공백 불가 |
| `category` | string | 필수, 공백 불가, 최대 50자 |
| `createdAt` | string | ISO-8601 UTC (`Instant`). 서버가 생성 |

---

## POST /records

레코드를 하나 만들어요.

**요청 본문**

```json
{
  "title": "첫 기록",
  "content": "본문 내용",
  "category": "news"
}
```

**응답 `201 Created`**

```json
{
  "id": "0K3QYH1N6A8ZP",
  "title": "첫 기록",
  "content": "본문 내용",
  "category": "news",
  "createdAt": "2026-12-07T01:20:18.504Z"
}
```

**예시**

```bash
curl -X POST http://localhost:8080/records \
  -H 'Content-Type: application/json' \
  -d '{"title":"첫 기록","content":"본문 내용","category":"news"}'
```

## GET /records/{id}

PK로 레코드 하나를 조회해요.

| 경로 변수 | 타입 | 설명 |
| --- | --- | --- |
| `id` | string | TSID 13자 |

**응답 `200 OK`**: Record 객체 (위와 같은 형태)

```bash
curl http://localhost:8080/records/0K3QYH1N6A8ZP
```

## GET /records/ping

DB를 거치지 않고 `pong`을 돌려줘요. 부하 실험에서 앱·Tomcat만의 처리량 기준선으로 써요.

**응답 `200 OK`** (`text/plain`)

```
pong
```

## Actuator

| 경로 | 용도 |
| --- | --- |
| `GET /actuator/health` | 헬스체크 |
| `GET /actuator/metrics` | Micrometer 메트릭 목록 |
| `GET /actuator/prometheus` | Prometheus 스크레이프 엔드포인트 |

Tomcat MBean 등록(`server.tomcat.mbeanregistry.enabled: true`)을 켜 두어 Tomcat 스레드 메트릭도 나와요.

## 오류 응답

**전역 예외 처리기(`@ControllerAdvice`)가 아직 없어요.** 그래서 아래 경우는 모두 Spring 기본 오류 응답 `500`으로 끝나요.

| 상황 | 발생 예외 | 현재 상태 코드 |
| --- | --- | --- |
| 필드 누락·공백·길이 초과 | `IllegalArgumentException` | `500` |
| `id`가 TSID 형식이 아님 | `IllegalArgumentException` (`Tsid.from`) | `500` |
| 해당 `id`의 레코드 없음 | `RecordNotFoundException` | `500` |
| JSON 파싱 실패 | `HttpMessageNotReadableException` | `400` |

기본 오류 본문 예시:

```json
{
  "timestamp": "2026-12-07T01:20:18.504+00:00",
  "status": 500,
  "error": "Internal Server Error",
  "path": "/records/0K3QYH1N6A8ZP"
}
```

## 데이터베이스 스키마

앱은 테이블을 만들지 않아요. 아래 DDL로 미리 만들어 두어야 해요.

```sql
CREATE TABLE records (
  id         BIGINT       NOT NULL,
  title      VARCHAR(100) NOT NULL,
  content    TEXT         NOT NULL,
  category   VARCHAR(50)  NOT NULL,
  created_at DATETIME(6)  NOT NULL,
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 10-index-explain 실험에서 사용
CREATE INDEX idx_records_category ON records (category);
```
