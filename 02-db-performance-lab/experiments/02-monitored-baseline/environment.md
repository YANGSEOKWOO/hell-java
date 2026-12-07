# 실험 환경 — 02-monitored-baseline

- 실험 일시: 2026-12-06 21:23:56 ~ 21:30:29 (Asia/Seoul, UTC+09:00)
- 목적: DB 접근 없는 Baseline Ping 부하 테스트를 Prometheus 모니터링과 함께 다시 측정

## 하드웨어 / OS

| 항목 | 값 |
|---|---|
| 머신 | Apple M4 Pro |
| CPU | 12코어 (Performance 8 + Efficiency 4) |
| 메모리 | 24 GiB |
| OS | macOS 26.6.2 |
| 배치 | k6, Spring Boot 앱이 같은 호스트에서 실행됨. Prometheus·Grafana는 Docker 컨테이너 |

## 애플리케이션

| 항목 | 값 |
|---|---|
| 프로젝트 | `hell-java/02-db-performance-lab/application` (클래스패스로 확인) |
| 실행 방식 | IntelliJ Run (Gradle 빌드 클래스 디렉터리) |
| JVM | OpenJDK 25.0.5.1 (Homebrew) |
| JVM 옵션 | `-XX:TieredStopAtLevel=1` (IntelliJ 기본값, C1 컴파일러만 사용) |
| 힙 최대 | G1 Old Gen max 6 GiB (`-Xmx` 미지정, 물리 메모리의 1/4) |
| GC | G1 |
| Spring Boot | 4.1.3 |
| Micrometer Prometheus Registry | 1.17.3 |
| 코드 기준 | 커밋 `58a9303` + 커밋되지 않은 변경 (`build.gradle`, `application.yaml`, `RecordResponse.java` 괄호 수정) |
| 앱 기동 시각 | `process_start_time_seconds` = 1796559791.966 (실험 전후 동일 → 실험 중 재시작 없음) |

## Tomcat 설정

`application.yaml`에는 `server.tomcat.mbeanregistry.enabled: true`만 있어요. 나머지는 Spring Boot 기본값이에요.

| 항목 | 값 | 출처 |
|---|---|---|
| max threads | 200 | `tomcat_threads_config_max_threads` 측정값 |
| 유휴 시 current threads | 10~11 | `tomcat_threads_current_threads` 측정값 |
| max-connections / accept-count | 설정 파일에 명시 없음 (Spring Boot 기본값) | — |
| HikariCP | `maximum-pool-size: 10`, `minimum-idle: 10` (이번 엔드포인트는 DB 미사용) | `application.yaml` |

## 부하 도구

| 항목 | 값 |
|---|---|
| k6 | v2.4.0 (darwin/arm64) |
| 스크립트 | `k6/01-baseline-ping.js` (수정 없음, `--vus`, `--duration 30s` 플래그로만 지정) |
| 대상 | `GET http://localhost:8080/records/ping` |
| 부하 모델 | Closed Model (고정 VU, Think Time 없음) |
| Warm-up | VU 10, 30초 → 30초 휴식 |
| 본 실험 | VU 1, 10, 50, 100, 200, 500 / 각 30초 / 실험 간 30초 휴식 |
| summaryTrendStats | avg, min, med, max, p(90), p(95), p(99), p(99.9) |

## 모니터링

| 항목 | 값 |
|---|---|
| Prometheus | `prom/prometheus:latest` 컨테이너, `scrape_interval: 1s`, `evaluation_interval: 1s` |
| Scrape 대상 | `host.docker.internal:8080/actuator/prometheus` (job `spring-boot`) |
| Grafana | `grafana/grafana:latest`, Prometheus 데이터소스 provisioning (`uid: prometheus`) |
| 수집 방식 | 실험 종료 후 Prometheus HTTP API `query_range`, step 1s |
| HTTP 지표 필터 | `uri="/records/ping"` (Actuator 요청 제외) |
| Docker VM | 12 CPU, 약 7.65 GiB. compose 리소스 설정 변경 없음 |
