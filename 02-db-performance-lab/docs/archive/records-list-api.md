# 기록장 목록 API

## 1. 사용자

- **외부 사용자:** 글을 읽고 찾는 방문자입니다. 로그인하지 않습니다.
- **작성자:** 글을 쓰는 사람입니다.

작성자를 구분하려면 `records`에 작성자 컬럼을 추가해야 합니다. 데이터 명세가 바뀌는 작업이라 이번 단계에서는 하지 않았습니다. 지금은 한 사람이 쓰는 단순 기록장으로 보고, 외부 사용자의 목록 조회만 다룹니다.

## 2. 사용자 시나리오 및 가정

- 사용자는 제목, 내용, 제목 + 내용 중 하나를 골라 글을 검색할 수 있다.
- 사용자는 카테고리로 글을 걸러 볼 수 있다. 검색어와 함께 걸 수 있다.
- 사용자는 최신순으로 글을 볼 수 있다. 오래된순도 고를 수 있다.
- 사용자는 "더 보기"로 다음 12개를 이어서 볼 수 있다.

## 3. API 스키마

`GET /records`

| 파라미터 | 값 | 필수 | 기본값 |
|---|---|---|---|
| `category` | 카테고리 이름 (정확히 일치) | X | 전체 |
| `q` | 검색어, 2자 이상 | X | 없음 |
| `scope` | `TITLE` / `CONTENT` / `TITLE_CONTENT` | X | `TITLE` |
| `sort` | `LATEST` / `OLDEST` | X | `LATEST` |
| `cursor` | 이전 응답의 `nextCursor` | X | 처음부터 |

요청 예: `GET /records?category=AI&q=CUDA&scope=TITLE&sort=LATEST`

응답 (200):

```json
{
  "items": [
    {
      "id": "0HES5Q8N0YGHN",
      "title": "슈퍼컴퓨터 GPU 성능",
      "category": "AI",
      "summary": "본문 앞 100자",
      "createdAt": "2024-10-02T12:00:00Z"
    }
  ],
  "nextCursor": "0FBQM1BX0TVC1"
}
```

- 한 번에 12개를 반환합니다. `nextCursor`가 `null`이면 마지막 묶음입니다.
- `summary`는 본문 앞 100자(`LEFT(content, 100)`)입니다. 본문 전체는 `GET /records/{id}`로 조회합니다.

## 4. 인덱스 위치

| 인덱스 | 쓰는 곳 | 사유 |
|---|---|---|
| `PRIMARY (id)` | 정렬, 더 보기 | id가 TSID라서 생성 시각 순서와 같습니다. PK를 거꾸로 읽으면 최신순, 앞에서 읽으면 오래된순입니다. 그래서 `created_at` 인덱스를 따로 만들지 않았습니다. |
| `idx_records_category (category)` | 카테고리 필터 | 보조 인덱스 끝에 PK가 붙어 있어서, 같은 카테고리 안의 글은 이미 id 순서입니다. 카테고리 하나를 골라 거꾸로 읽으면 정렬(filesort) 없이 최신 12개가 나옵니다. 비교 결과는 6절에 있습니다 |
| 검색어: 인덱스 없음 (`LIKE`) | 제목·내용 검색 | FULLTEXT(ngram) 인덱스와 비교한 결과 채택하지 않았습니다. 이유는 5절에 있습니다 |

## 5. 검색 방식 비교: LIKE vs FULLTEXT(ngram)

### 5-1. 비교한 후보

| 후보 | 쿼리 | 인덱스 |
|---|---|---|
| LIKE | `WHERE title LIKE '%검색어%' ORDER BY id DESC LIMIT 13` | 없음 (PK 순서로 읽으며 거름) |
| FULLTEXT(ngram) | `WHERE MATCH(title) AGAINST('"검색어"' IN BOOLEAN MODE) ORDER BY id DESC LIMIT 13` | `FULLTEXT(title) WITH PARSER ngram`, `FULLTEXT(title, content) WITH PARSER ngram` |

FULLTEXT 기본 파서는 비교하지 않았습니다. 기본 파서는 띄어쓰기로 단어를 나눕니다. 그래서 "엔비디아의"처럼 조사가 붙은 한국어 단어나 단어 중간 글자는 찾지 못합니다. ngram 파서는 글자를 2자씩 잘라 색인하므로 `LIKE '%검색어%'`와 같은 결과를 냅니다.

### 5-2. 측정 방법

- 데이터: 기록장 형태의 글 100만 건 (`journal_lab` DB)
- 요청: 목록 첫 화면, 최신순 (`LIMIT 13` = 화면에 보일 12개 + 더 보기 버튼을 띄울지 확인용 1개)
- 시간: `EXPLAIN ANALYZE`의 실제 실행 시간. 워밍업 1회 후 5회 측정한 중앙값
- 검색어: 흔한 단어, 중간 단어, 드문 단어, 결과 0건 단어 4종

### 5-3. 결과: 제목 검색

| 검색어 | 매칭 글 수 | LIKE 시간 (읽은 행) | FULLTEXT 시간 (읽은 행) |
|---|---|---|---|
| 흔함 `엔비디아` | 334,857 | **0.05ms** (40) | **오류** `FTS query exceeds result cache limit` |
| 중간 `CUDA` | 4,830 | **1.2ms** (2,462) | 250ms (13) |
| 드묾 `나라쿠` | 210 | 240ms (63,385) | **0.33ms** (13) |
| 0건 `블랙웰울트라` | 0 | 3,495ms (1,000,001) | **0.008ms** (0) |

### 5-4. 결과: 제목 + 내용 검색

| 검색어 | 매칭 글 수 | LIKE 시간 (읽은 행) | FULLTEXT 시간 (읽은 행) |
|---|---|---|---|
| 흔함 `개발자` | 431,001 | **0.08ms** (28) | **오류** (같은 오류) |
| 중간 `나라쿠` | 5,741 | **4.2ms** (1,801) | 261ms (13) |
| 드묾 `주하아시` | 290 | 60ms (26,828) | **0.82ms** (13) |
| 0건 `블랙웰울트라` | 0 | 5,464ms (1,000,001) | **0.007ms** (0) |

### 5-5. 원인 (EXPLAIN ANALYZE)

**LIKE: 인덱스를 타지 않습니다.** 
- PK를 최신 글부터 읽으면서 한 줄씩 거르고, 12개가 차면 멈춥니다.(LIMIT가 12이므로 )
- 흔한 단어는 금방 차서 빠르다, 하지만 결과가 0건이면 100만 건을 끝까지 읽는다.

```
-> Limit: 13 row(s)
    -> Filter: (records.title like '%나라쿠%')
        -> Index scan on records using PRIMARY (reverse)   (rows=63385)
```

**FULLTEXT: 인덱스를 탑니다.**
- 단어가 든 글 목록을 색인에서 바로 꺼내기 때문에 . 다만 그 목록은 id 순서가 아닙니다. 그래서 매칭된 글을 **전부** 모은 뒤 id로 정렬(filesort)하고 13개를 잘라서 오래걸린다.

```
-> Limit: 13 row(s)
    -> Sort row IDs: records.id DESC, limit input to 13 row(s) per chunk
        -> Filter: (match records.title against ('"나라쿠"' in boolean mode))
            -> Full-text index search on records using ft_records_title   (rows=210)
```

### 5-6. 비용

| 항목 | 인덱스 없음 | FULLTEXT(title) 추가 | FULLTEXT(title, content) 추가 |
|---|---|---|---|
| 인덱스 생성 시간 | - | 20.5초 | 411초 |
| 글 1,000건 INSERT | 23ms | 27ms | 187ms (약 8배) |

### 5-7. LIMIT과의 상관관계

**LIMIT이 클수록 LIKE가 불리해집니다.**

| 검색어 (제목) | LIMIT | LIKE 시간 (읽은 행) | FULLTEXT 시간 (읽은 행) |
|---|---|---|---|
| 중간 `CUDA` | 13 | **2ms** (2,462) | 274ms (4,830) |
| | 100 | **7.5ms** (19,432) | 220ms (4,830) |
| | 1000 | 709ms (198,297) | **219ms** (4,830) |

**더 보기를 계속 눌러도 속도는 첫 화면과 비슷합니다.** 아래 표의 "50만 번째 글 이후"는 더 보기를 계속 눌러 목록 중간(50만 번째 글)까지 내려간 상황입니다.

| 검색어 (제목, 최신순) | LIKE: 첫 화면 → 50만 번째 글 이후 | FULLTEXT: 첫 화면 → 50만 번째 글 이후 |
|---|---|---|
| 흔함 `엔비디아` | 0.05ms → 0.04ms | 오류 → 오류 |
| 중간 `CUDA` | 1.2ms → 1.6ms | 250ms → 253ms |
| 드묾 `나라쿠` | 240ms → 185ms | 0.33ms → 0.31ms |
| 0건 `블랙웰울트라` | 3,495ms → 1,748ms | 0.008ms → 0.007ms |

### 5-8. 결론: LIKE를 선택

- 이 서비스는 한 번에 12개만 보여 주고, DB에서는 13개만 읽습니다. 그래서 LIKE는 흔하거나 중간인 검색어에서 일찍 멈춰 빠르기 때문에 LIKE로 선택
- 선택 기준은 최악의 경우를 상정합니다. LIKE의 최악은 느린 응답이고, FULLTEXT의 최악은 실패입니다. 그래서 12개씩 보여 주는 이 서비스에서는 LIKE를 선택했습니다.


## 6. 카테고리 필터: 인덱스 없음 vs `idx_records_category`

### 6-1. 비교한 후보

| 후보 | 쿼리 | 인덱스 |
|---|---|---|
| 인덱스 없음 | `WHERE category = 'AI' ORDER BY id DESC LIMIT 13` | 없음 (PK 순서로 읽으며 거름) |
| 카테고리 인덱스 | 같은 쿼리 | `CREATE INDEX idx_records_category ON records (category)` |

두 종류로 측정
- 흔한 카테고리 `AI`: 전체의 50% (500,000건)
- 드문 카테고리 `인터뷰`: 전체의 0.01% (100건)


### 6-2. 결과 (최신순)

| 카테고리 | 위치 | 인덱스 없음: 시간 (읽은 행) | 카테고리 인덱스: 시간 (읽은 행) | 인덱스 사용 시 실행 계획 |
|---|---|---|---|---|
| `AI` (50%) | 첫 화면 | 0.03ms (25) | 0.03ms (12) | `idx_records_category` 역순 |
| `AI` (50%) | 50만 번째 글 이후 | 0.02ms (24) | 0.02ms (24) | `PRIMARY` 역순 (옵티마이저가 PK를 고름) |
| `인터뷰` (0.01%) | 첫 화면 | **89ms** (130,000) | **0.05ms** (12) | `idx_records_category` 역순 |
| `인터뷰` (0.01%) | 50만 번째 글 이후 | **153ms** (129,999) | **0.22ms** (100) | 두 인덱스 교집합 + 정렬 |

결론: `AI`는 인덱스가 있든 없든 빠릅니다(50만 번째 글 이후에서는 옵티마이저가 PK를 고름). `인터뷰`는 인덱스가 없으면 89~153ms, 있으면 0.05~0.22ms가 걸렸습니다.

### 6-3. EXPLAIN ANALYZE

```
-> Limit: 13 row(s)
    -> Filter: (records.category = '인터뷰')
        -> Index scan on records using PRIMARY (reverse)   (rows=130000)
```

```
-> Limit: 13 row(s)
    -> Index lookup on records using idx_records_category (category='인터뷰') (reverse)   (rows=13)
```

**50만 번째 글 이후 에서는 옵티마이저가 상황에 따라 다른 길을 고릅니다.**
- `AI`: 인덱스가 있어도 PK를 고릅니다. 글 두 개 중 하나가 `AI`라 PK로 읽어도 금방 12개가 차기 때문입니다.
- `인터뷰`: 카테고리 인덱스와 PK의 커서 범위(`id < 커서`)를 교집합해서 읽습니다. 그 뒤 정렬(filesort)합니다. 정렬은 생기지만 대상이 50건뿐이라 0.22ms로 끝납니다.

### 6-4. 비용

| 항목 | 값 |
|---|---|
| 인덱스 크기 | 22.55 MiB (테이블 1,417 MiB의 약 1.6%) |
| 인덱스 생성 시간 | 1.8초 |
| 글 1,000건 INSERT | 인덱스 없음 23.4ms, 있음 22.8ms (차이 없음) |

결론: `idx_records_category`를 추가

