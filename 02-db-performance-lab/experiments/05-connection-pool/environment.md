# 실험 05 환경 — HikariCP Connection Pool 크기

- 독립변수: `maximum-pool-size` = `minimum-idle` = 1, 5, 10, 20, 50
- 적용 방법: `application.yaml`은 그대로 두고 CLI 인자 `--spring.datasource.hikari.maximum-pool-size=N --spring.datasource.hikari.minimum-idle=N`로 앱을 재기동했어요
- 적용 확인: 재기동 후 `hikaricp_connections_max`, `hikaricp_connections_min` 메트릭 (`sql/pool-N-config.json`)
- 고정: MySQL CPU 2, Memory 2GiB, Buffer Pool 128MiB, 데이터 1,000,000건, random PK 패턴(`04-large-dataset/sql/ids-1000000.json`)
- 실험 후 pool 10으로 재기동해 복원했어요

## 공통 환경

| 항목 | 값 |
|---|---|
| 호스트 | Apple M4 Pro, 12코어(P8+E4), 24 GiB, macOS 26.6.2 |
| 배치 | k6, Spring Boot는 호스트에서 실행. MySQL·Prometheus·Grafana는 Docker Desktop(VM 12 CPU, 약 7.65 GiB) |
| JVM | OpenJDK 25.0.5.1 (Homebrew), G1, `-Xmx` 미지정(최대 힙 6 GiB) |
| 앱 실행 | CLI `java -XX:TieredStopAtLevel=1 -Dfile.encoding=UTF-8 -jar performance-lab-0.0.1-SNAPSHOT.jar` (`experiments/scripts/app.sh`) |
| IntelliJ와의 차이 | IntelliJ는 `-XX:TieredStopAtLevel=1`, `-javaagent:idea_rt.jar`, `-Dspring.output.ansi.enabled=always`, stdout/stderr 인코딩 옵션을 추가했어요. 기준 실험(02)과 맞추려고 `TieredStopAtLevel=1`은 CLI에도 유지했고, javaagent·ANSI 옵션은 뺐어요 |
| Spring Boot | 4.1.3, Tomcat max threads 200(기본값), Micrometer Prometheus 1.17.3 |
| HikariCP | 기준 `maximum-pool-size` 10, `minimum-idle` 10 (실험 05만 CLI 인자로 변경) |
| datasource | `jdbc:mysql://localhost:3306/performance_lab?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true` |
| MySQL | 8.4.13, 컨테이너 `lab-mysql` (compose 프로젝트 `db_study`, 경로 `/Users/swyang/Desktop/Project/db_study`, 볼륨 `db_study_mysql-data`). 이 레포의 compose가 아니라 db_study compose로 만든 기존 컨테이너를 그대로 썼어요 |
| MySQL 기준 자원 | CPU 2.0, Memory 2 GiB(swap 포함 동일 = swap 없음), Buffer Pool 128 MiB, `innodb_flush_method=O_DIRECT` |
| k6 | v2.4.0, Closed Model(sleep 없음), warm-up VU 10 30초(결과 제외), 측정 30초, 휴식 30초 |
| Prometheus | scrape 1s, `query_range` step 1s |
| MySQL 상태 수집 | `SHOW GLOBAL STATUS` 1초 목표 폴링 + 각 k6 실행 직전·직후 스냅샷 |
| Docker 수집 | Docker Engine API `/containers/lab-mysql/stats?stream=true` (약 1초) |
