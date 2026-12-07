# 실험 10 결과 — Index 및 EXPLAIN 비교 (SQL 전용)

- 데이터: records 1,000,001건. 선택도: rare ≈ 0.01%, c07 ≈ 1%, common ≈ 50%
- 부하: 동시 10개 mysql 클라이언트가 `LIMIT 100` 쿼리를 반복 실행 (반환 건수 통제)
- 전체 결과 쿼리는 EXPLAIN ANALYZE와 단일 실행 시간으로만 비교했어요
- HTTP RPS/Latency: 기존 API에 category 조회 엔드포인트가 없어 측정하지 않았어요 (비즈니스 로직 변경 금지)

## 인덱스 크기 (MiB)

| 인덱스 상태 | 인덱스별 크기 |
|---|---|
| single | PRIMARY 581.00, idx_records_category 22.55 |
| none | PRIMARY 581.00 |
| composite | PRIMARY 581.00, idx_exp10_category_title 35.59 |

## 실행 계획과 실행 시간

| 인덱스 | SELECT | category | 반환 행 | type | key | 예상 rows | Extra | ANALYZE 전체 ms | 단일 실행 s | ANALYZE LIMIT100 ms |
|---|---|---|---:|---|---|---:|---|---:|---:|---:|
| single | `*` | rare | 100 | ref | idx_records_category | 100 | NULL | 6.58 | 0.072 | 0.192 |
| single | `*` | c07 | 10,202 | ref | idx_records_category | 18362 | NULL | 327.0 | 0.316 | 1.14 |
| single | `*` | common | 500,000 | ALL | NULL | 939014 | Using where | 798.0 | 1.814 | 0.311 |
| single | `id, category` | rare | 100 | ref | idx_records_category | 100 | Using index | 0.0202 | 0.06 | 0.0277 |
| single | `id, category` | c07 | 10,202 | ref | idx_records_category | 18362 | Using index | 1.1 | 0.067 | 0.067 |
| single | `id, category` | common | 500,000 | ref | idx_records_category | 469507 | Using index | 58.5 | 0.181 | 0.0488 |
| single | `id, category, title` | rare | 100 | ref | idx_records_category | 100 | NULL | 3.51 | 0.073 | 0.191 |
| single | `id, category, title` | c07 | 10,202 | ref | idx_records_category | 18362 | NULL | 250.0 | 0.301 | 3.53 |
| single | `id, category, title` | common | 500,000 | ALL | NULL | 939014 | Using where | 661.0 | 0.96 | 0.474 |
| none | `*` | rare | 100 | ALL | NULL | 963092 | Using where | 753.0 | 0.915 | 853.0 |
| none | `*` | c07 | 10,202 | ALL | NULL | 963092 | Using where | 819.0 | 0.855 | 10.5 |
| none | `*` | common | 500,000 | ALL | NULL | 963092 | Using where | 701.0 | 1.892 | 0.0575 |
| none | `id, category` | rare | 100 | ALL | NULL | 963092 | Using where | 571.0 | 0.841 | 779.0 |
| none | `id, category` | c07 | 10,202 | ALL | NULL | 963092 | Using where | 768.0 | 0.822 | 1.67 |
| none | `id, category` | common | 500,000 | ALL | NULL | 963092 | Using where | 638.0 | 0.885 | 0.0703 |
| none | `id, category, title` | rare | 100 | ALL | NULL | 963092 | Using where | 854.0 | 0.81 | 788.0 |
| none | `id, category, title` | c07 | 10,202 | ALL | NULL | 963092 | Using where | 778.0 | 0.776 | 1.57 |
| none | `id, category, title` | common | 500,000 | ALL | NULL | 963092 | Using where | 648.0 | 0.928 | 0.0575 |
| composite | `*` | rare | 100 | ref | idx_exp10_category_title | 100 | NULL | 0.85 | 0.082 | 0.214 |
| composite | `*` | c07 | 10,202 | ref | idx_exp10_category_title | 19422 | NULL | 258.0 | 0.38 | 1.67 |
| composite | `*` | common | 500,000 | ALL | NULL | 963092 | Using where | 647.0 | 1.847 | 0.211 |
| composite | `id, category` | rare | 100 | ref | idx_exp10_category_title | 100 | Using index | 0.0195 | 0.062 | 0.0261 |
| composite | `id, category` | c07 | 10,202 | ref | idx_exp10_category_title | 19422 | Using index | 0.93 | 0.073 | 0.073 |
| composite | `id, category` | common | 500,000 | ref | idx_exp10_category_title | 481546 | Using index | 82.4 | 0.172 | 0.0673 |
| composite | `id, category, title` | rare | 100 | ref | idx_exp10_category_title | 100 | Using index | 0.023 | 0.062 | 0.0257 |
| composite | `id, category, title` | c07 | 10,202 | ref | idx_exp10_category_title | 19422 | Using index | 1.01 | 0.071 | 0.0467 |
| composite | `id, category, title` | common | 500,000 | ref | idx_exp10_category_title | 481546 | Using index | 48.2 | 0.19 | 0.0463 |

## LIMIT 100 동시 부하 (10 클라이언트)

| 인덱스 | SELECT | category | 쿼리 수 | QPS | 평균 지연 ms | Docker CPU% avg | ΔRows_read | BP Hit | ΔData reads | Blk read MiB |
|---|---|---|---:|---:|---:|---:|---:|---:|---:|---:|
| single | `*` | rare | 20,000 | 2,588.54 | 3.863 | 198.5 | 2,000,000 | 1.0 | 0 | 0.0 |
| single | `*` | c07 | 20,000 | 2,418.3 | 4.135 | 202.9 | 2,000,000 | 0.999995 | 43 | 0.0 |
| single | `*` | common | 20,000 | 2,340.44 | 4.273 | 198.2 | 2,000,000 | 0.999999 | 9 | 0.0 |
| single | `id, category` | rare | 20,000 | 18,053.75 | 0.554 | 117.6 | 2,000,000 | 1.0 | 0 | None |
| single | `id, category` | c07 | 20,000 | 18,048.16 | 0.554 | 178.1 | 2,000,000 | 1.0 | 0 | None |
| single | `id, category` | common | 20,000 | 16,713.23 | 0.598 | 138.5 | 2,000,000 | 1.0 | 0 | 0.0 |
| single | `id, category, title` | rare | 20,000 | 2,613.79 | 3.826 | 190.8 | 2,000,000 | 1.0 | 0 | 0.0 |
| single | `id, category, title` | c07 | 8,490 | 1,314.92 | 7.605 | 192.5 | 849,000 | 0.999994 | 41 | 0.0 |
| single | `id, category, title` | common | 20,000 | 1,124.79 | 8.891 | 193.7 | 2,000,000 | 1.0 | 6 | 0.0 |
| none | `*` | rare | 30 | 0.8 | 12504.088 | 201.2 | 29,700,060 | 0.998349 | 96,927 | 1423.84 |
| none | `*` | c07 | 2,850 | 305.14 | 32.771 | 195.8 | 27,696,300 | 0.999991 | 249 | 0.0 |
| none | `*` | common | 20,000 | 4,075.33 | 2.454 | 152.9 | 4,020,000 | 1.0 | 0 | 0.0 |
| none | `id, category` | rare | 30 | 3.18 | 3144.752 | 195.0 | 29,700,060 | 0.962493 | 95,919 | 1338.66 |
| none | `id, category` | c07 | 17,960 | 979.93 | 10.205 | 199.9 | 174,535,280 | 1.0 | 1 | 0.0 |
| none | `id, category` | common | 20,000 | 17,548.37 | 0.57 | 190.3 | 4,020,000 | 1.0 | 0 | None |
| none | `id, category, title` | rare | 30 | 3.14 | 3186.363 | 194.3 | 29,700,060 | 0.962512 | 95,916 | 1258.36 |
| none | `id, category, title` | c07 | 19,100 | 957.97 | 10.439 | 199.1 | 185,613,800 | 1.0 | 0 | 0.0 |
| none | `id, category, title` | common | 20,000 | 17,081.41 | 0.585 | 129.5 | 4,020,000 | 1.0 | 0 | 0.0 |
| composite | `*` | rare | 20,000 | 2,793.11 | 3.58 | 189.5 | 2,000,000 | 1.0 | 0 | 0.0 |
| composite | `*` | c07 | 17,960 | 2,395.42 | 4.175 | 184.9 | 1,796,000 | 0.999996 | 33 | 0.52 |
| composite | `*` | common | 20,000 | 2,426.05 | 4.122 | 198.0 | 2,000,000 | 0.999999 | 10 | 0.0 |
| composite | `id, category` | rare | 20,000 | 19,461.33 | 0.514 | 190.7 | 2,000,000 | 1.0 | 0 | None |
| composite | `id, category` | c07 | 20,000 | 17,153.26 | 0.583 | 116.3 | 2,000,000 | 1.0 | 0 | None |
| composite | `id, category` | common | 20,000 | 15,891.36 | 0.629 | 128.7 | 2,000,000 | 1.0 | 0 | None |
| composite | `id, category, title` | rare | 20,000 | 15,588.65 | 0.641 | 160.0 | 2,000,000 | 1.0 | 0 | None |
| composite | `id, category, title` | c07 | 20,000 | 14,446.55 | 0.692 | 208.3 | 2,000,000 | 1.0 | 0 | None |
| composite | `id, category, title` | common | 20,000 | 13,980.66 | 0.715 | 179.9 | 2,000,000 | 1.0 | 0 | None |

- 예상 rows는 EXPLAIN 추정치, 실제 탐색 행 수는 `sql/{조건}.txt`의 EXPLAIN ANALYZE `rows=`와 ΔRows_read를 보세요.
- 평균 지연 = 경과 시간 × 동시 클라이언트 수 ÷ 쿼리 수 (클라이언트 측 근사값)
- 부하 쿼리 수는 LIMIT 100 단일 실행 시간으로 정해서 조건마다 달라요
