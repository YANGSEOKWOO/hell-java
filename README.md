# hell-java

Java · Spring Boot 학습 프로젝트를 모아 두는 저장소예요.
각 디렉터리는 **독립된 Gradle 프로젝트**이며, 멀티 모듈로 묶여 있지 않아요.

## 프로젝트

| 디렉터리 | 목적 |
| --- | --- |
| `01-board/` | Spring Boot 게시판 CRUD 예제. AOP 로깅, JPA Repository 구성 연습 |
| `02-db-performance-lab/` | MySQL·PostgreSQL 성능 비교 실험실. Docker Compose로 DB를 띄우고 k6로 부하를 줘요 |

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
└── 02-db-performance-lab/
    ├── compose.yaml           # MySQL 8.4, PostgreSQL 17 (각 2 CPU / 2 GB)
    ├── application/           # 실험용 Spring Boot 앱 (Gradle 프로젝트)
    └── k6/                    # 부하 테스트 스크립트
```

## 실행

```bash
# 01-board
cd 01-board && ./gradlew bootRun

# 02-db-performance-lab
cd 02-db-performance-lab
docker compose up -d
(cd application && ./gradlew bootRun)
k6 run k6/basic.js
```

> `compose.yaml`과 `application.yaml`의 계정(`lab`/`lab`, `root`)은 로컬 실험 전용 값이에요.
> 컨테이너 포트는 `127.0.0.1`에만 바인딩돼요.

IntelliJ에서는 저장소 루트가 아니라 `01-board/`, `02-db-performance-lab/application/`을 각각 프로젝트로 열어요.
