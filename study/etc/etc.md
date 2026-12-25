## 개선 리스트

### 코드 패턴 부분
1. 롤백 부분 처리
   2. Publisher에서 안되면, insert try catch, rollback, throw
   3. 롤백에서 Exception이 터졌을 때 잡히게 한다.
2. API 서버가 두대 이상일 때의 스케줄러 동시성 제한
   - 추가적으로 SQS에 최대 몇 분까지 스케줄러로 돌게하고, 안된 경우 실패할 것인가 ? 

### 설계 확장
1. 알림이 과연 title, content만으로 충분한가?
   - 인터페이스를 추가해서, SNS, Email, Slack 등 다양한 알림 채널을 지원할 수 있도록 한다.
2. 알림 발송 실패 시 재시도 정책은 어떻게 할 것인가?



### etc
1. Spring boot 테스트 