# 실험 08 환경 — InnoDB Buffer Pool 크기

- 독립변수: `innodb_buffer_pool_size` = 128, 256, 512, 1024 MiB
- 적용 방법: `SET PERSIST innodb_buffer_pool_size` 후 `docker restart lab-mysql`
- 캐시 예열 절차(모든 조건 동일): MySQL 재시작으로 Buffer Pool을 비운 뒤 random PK warm-up(VU 10, 30초)
  - 재시작 때 이전 덤프가 다시 올라오지 않도록 실험 동안만 `innodb_buffer_pool_filename='ib_buffer_pool_exp08_none'`(없는 파일), `innodb_buffer_pool_dump_at_shutdown=OFF`를 PERSIST로 두었어요
  - 첫 시도는 `SET PERSIST_ONLY innodb_buffer_pool_load_at_startup`이 ERROR 1238(non persistent read only)로 실패했어요. 로그는 `attempt1-failed/`에 있어요
  - 예열 직후 상태는 각 조건 VU 10 측정의 `mysql/*.json` pre_snapshot(`Innodb_buffer_pool_pages_data`)에 있어요
- 적용 확인: `sql/bp-*-apply.json` (요청값, 실제값, warm-up 요청 수)
- 실제 데이터 크기: `04-large-dataset/summary.md`의 1,000,000건 행
- 고정: CPU 2, Memory 2GiB, Pool 50(minimum-idle 동일, 실험 05 후보), 데이터 1,000,000건, random PK 패턴
- 실험 후 `RESET PERSIST`로 세 설정을 지우고 재시작해 128MiB, 기본 덤프 파일·dump_at_shutdown=ON으로 복원했어요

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
| MySQL 기준 자원 | CPU 2.0, Memory 2 GiB(swap 포함 동일 = swap 없음), Buffer Pool 1152 MiB, `innodb_flush_method=O_DIRECT` |
| k6 | v2.4.0, Closed Model(sleep 없음), warm-up VU 10 30초(결과 제외), 측정 30초, 휴식 30초 |
| Prometheus | scrape 1s, `query_range` step 1s |
| MySQL 상태 수집 | `SHOW GLOBAL STATUS` 1초 목표 폴링 + 각 k6 실행 직전·직후 스냅샷 |
| Docker 수집 | Docker Engine API `/containers/lab-mysql/stats?stream=true` (약 1초) |
