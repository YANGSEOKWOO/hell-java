# 실험 04 환경 — 대량 데이터 및 랜덤 PK 조회

- 대상: `GET /records/{id}` (`k6/03-mysql-random-pk.js`), VU 10·100·500
- 데이터 규모: 1,000 → 10,000 → 100,000 → 1,000,000건 누적 적재 (`scripts/load_data.py`)
  - 실험 데이터 식별: `title LIKE 'exp04-%'`. 실험 03 시드 1건(category `exp03`)이 함께 있어요
  - PK: 앱과 같은 TSID 형식(2020-01-01 기준 ms << 22 | 22bit). 1,000행마다 ms 1 증가
  - 적재: 1,000행 multi-row INSERT를 `docker exec -i mysql`로 전송. 적재 시간은 측정에서 제외했고, 적재 후 30초 쉬었어요
  - content 500자, category 분포는 `load_data.py` 머리말 참고
- 조회 패턴
  - same: ID 목록의 첫 ID 하나만 반복 조회
  - random: seed 42로 섞은 전체 ID 목록(`sql/ids-{N}.json`)을 VU마다 다른 오프셋(`(VU-1)*7919 + ITER`)에서 순서대로 조회
- 각 조건마다 warm-up(VU 10, 30초)을 새로 했어요. 같은 데이터 규모의 same → random 순서예요
- Buffer Pool Hit Ratio는 각 VU 구간 Delta 기준이에요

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
