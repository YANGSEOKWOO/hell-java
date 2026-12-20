# hell-java

Java · Spring Boot 학습 프로젝트를 모아 두는 저장소
각 디렉터리는 **독립된 Gradle 프로젝트**이며, 멀티 모듈로 묶여 있지 않다.

## 프로젝트

| 디렉터리 | 목적 |
| --- | --- |
| `01-board/` | Spring Boot 게시판 CRUD 예제. AOP 로깅, JPA Repository 구성 연습 |
| `02-db-performance-lab/` | MySQL·PostgreSQL 성능 비교 실험실. Docker Compose로 DB를 띄우고 k6로 부하를 줘요 |
| `03-alarm-system/` | 알림 시스템 1차. api가 알림을 받아 MySQL에 저장하고 Amazon SQS에 넣으면 worker가 꺼내 로그를 남긴다. 멱등성 키로 중복 등록 방지 |

## 디렉터리 구조

```
hell-java/
├── .gitignore
├── README.md
├── 01-board/                  # 게시판 (Gradle 프로젝트)
│   ├── gradle/
│   ├── src/
│   ├── build.gradle
│   ├── settings.gradle
│   ├── gradlew / gradlew.bat
│   └── test.http              # HTTP 요청 예시
├── 02-db-performance-lab/
│   ├── compose.yaml           # MySQL 8.4, PostgreSQL 17 (각 2 CPU / 2 GB)
│   ├── application/           # 실험용 Spring Boot 앱 (Gradle 프로젝트)
│   └── k6/                    # 부하 테스트 스크립트
└── 03-alarm-system/           # 알림 시스템 (Gradle 멀티 모듈: api, worker)
    ├── compose.yaml           # MySQL 8.4, api, worker
    ├── .env.example           # SQS 큐 URL·임시 키 자리
    ├── api/                   # 알림 등록·조회 API, SQS 발행·재발행
    ├── worker/                # SQS 롱 폴링, 수신 로그
    ├── db/schema.sql          # notification 테이블
    └── docs/                  # 설계문서, spec, plan
```

