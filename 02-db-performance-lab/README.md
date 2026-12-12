# 02-db-performance-lab

단순한 PK 조회 API에 k6로 부하를 주고, 앱·커넥션 풀·MySQL 지표를 함께 관찰하는 실험실이에요.
병목이 어디서 생기는지 숫자로 확인하는 게 목적이에요.

## 구성

| 구성 요소 | 내용 |
| --- | --- |
| 앱 | Spring Boot 4.1 · Java 25 · `JdbcClient` · HikariCP (기본 pool 10) |
| DB | MySQL 8.4, PostgreSQL 17 (각 2 CPU / 2 GB, Docker Compose) |
| 부하 | k6 |
| 관측 | Actuator + Micrometer → Prometheus(1초 수집) → Grafana |

ID는 TSID를 써요. DB에는 `BIGINT`, API에는 13자 문자열로 나가요.

## 디렉터리

```
02-db-performance-lab/
├── compose.yaml        # mysql, postgres, prometheus, grafana
├── schema.sql          # records 테이블 DDL
├── application/        # 실험용 Spring Boot 앱 (Gradle 프로젝트)
├── docs/api-spec.md    # API 명세
├── k6/                 # 부하 스크립트
├── monitoring/         # Prometheus 수집 설정, Grafana 데이터소스
└── experiments/        # 실험별 결과, 실행 스크립트, 전체 요약
```

## 빠르게 실행하기

1. 인프라를 띄워요.

   ```bash
   docker compose up -d
   ```

2. `records` 테이블을 만들어요. DDL은 [`schema.sql`](schema.sql)에 있어요.

   ```bash
   docker exec -i lab-mysql mysql -ulab -plab performance_lab < schema.sql
   ```

3. 앱을 실행해요.

   ```bash
   cd application
   ./gradlew bootRun
   ```

4. 동작을 확인해요.

   ```bash
   curl http://localhost:8080/records/ping   # pong
   curl -X POST http://localhost:8080/records \
     -H 'Content-Type: application/json' \
     -d '{"title":"t","content":"c","category":"news"}'
   ```

## 접속 주소

| 서비스 | 주소 | 계정 |
| --- | --- | --- |
| 앱 | http://localhost:8080 | - |
| MySQL | `127.0.0.1:3306` / DB `performance_lab` | `lab` / `lab` |
| PostgreSQL | `127.0.0.1:5432` / DB `performance_lab` | `lab` / `lab` |
| Prometheus | http://localhost:9090 | - |
| Grafana | http://localhost:3000 | `admin` / `admin` (초기값) |

모든 포트는 `127.0.0.1`에만 열려요. 앱 설정은 MySQL을 바라봐요.

## API

| 메서드 | 경로 | 설명 |
| --- | --- | --- |
| `POST` | `/records` | 레코드 생성 |
| `GET` | `/records` | 기록장 목록 (분류·검색어·정렬·더 보기) |
| `GET` | `/records/{id}` | PK 단건 조회 |
| `GET` | `/records/ping` | DB 없이 `pong` (기준선) |
| `GET` | `/actuator/prometheus` | 메트릭 수집 |

요청·응답 형식과 오류 동작은 [`docs/api-spec.md`](docs/api-spec.md)를 보세요.


## 기록장 목록 API

이전 기록장 `GET /records` API의 설명, 사용자 가정, 인덱스 선택 이유, EXPLAIN 결과는 [`docs/archive/records-list-api.md`](docs/archive/records-list-api.md)에 보관했습니다.

## 부하 실험

| 스크립트 | 대상 |
| --- | --- |
| `k6/01-baseline-ping.js` | `/records/ping` 기준선 |
| `k6/02-mysql-pk-baseline.js` | 같은 PK 반복 조회 (`RECORD_ID` 필요) |
| `k6/03-mysql-random-pk.js` | 무작위 PK 조회 |

```bash
k6 run --vus 100 --duration 30s -e RECORD_ID=<TSID> k6/02-mysql-pk-baseline.js
```

커넥션 풀 크기는 실행 인자로 바꿔요.

```bash
java -jar application/build/libs/performance-lab-0.0.1-SNAPSHOT.jar \
  --spring.datasource.hikari.maximum-pool-size=50 \
  --spring.datasource.hikari.minimum-idle=50
```

## 실험 기록

실험별 결과는 `experiments/<번호>-<이름>/`에 있어요. 전체 지표는 [`experiments/overall-summary.md`](experiments/overall-summary.md)에 모았어요.

| 번호 | 주제 |
| --- | --- |
| 02 | 모니터링 붙인 ping 기준선 |
| 03 | MySQL PK 조회 기준선 |
| 04 | 데이터 1천~100만 건 |
| 05 | 커넥션 풀 크기 |
| 06–08 | DB CPU · 메모리 · 버퍼 풀 |
| 09 | 디스크 I/O (건너뜀) |
| 10 | 인덱스와 `EXPLAIN` |
