### @Scheduled
스프링 프레임워크에서 제공해주는 기능
- cron : 작업 수행 할 시간 설정
- zone : 수행할 시간의 타임존 설정
- fixedRate : 작업 시작 시간 기준으로 일정 간격마다 작업 설정
- fixedDelay : 이전 작업 종료 시간 기준으로 일정 간격 후에 작업을 실행하도록 설정 


만약 여러 개의 서버에서 동일한 스케줄링을 실행시키면 원하지 않는 결과가 발생할 수 있다.
=> 중복으로 스케줄링 되는 문제!

ShedLock이란 여러 개의 서버가 존재할 때 동일한 스케줄링이 반복적으로 수행되지 않도록 Lock을 걸어주는 라이브러리

- name varchar primary key  comment (락 이름)
- lock_until timestamp (락 유지 시간)
- locked_at (락 걸린 시간)
- locked_by (락 걸린 환경)


lockAtMostFor : 최대 락 유지 시간
lockAtLeastFor : 최소 락 유지 시간
이 설정값이 존재한다.

1. 최대 잠금시간(lockMostAtFor)이 최소 잠금시간(lockAtLeast) 보다 작을 경우
=> 애초부터 에러 

2. 현재 작업 중인 스케줄러의 수행시간이  다음 스케줄러가 실행되어야 하는 시간을 초과하여 작업이 끝난 경우
이전 작업이 끝난 후 설정한 시간 패턴에 맞게 실행된다.
- fixedDelay의 경우 이전 작업이 종료된 후 설정한 시간만큼 기다렸다가 다음 작업 실행
- fixedRate의 경우 실행 예정 시간보다 작업이 오래 걸리면 다음 실행이 지연될 수 있음
- 다른 서버의 Scheduler는 Lock 획득에 실패하면 해당 실행을 건너뜀


3. 현재 작업 중인 스케줄러의 수행시간이 최대 잠금시간(lockMostAtFor)을 초과하는 경우
- 기존 Scheduler의 작업이 끝나지 않았더라도 Lock이 만료됨
- 다른 서버에서 Lock을 획득하여 동일한 작업을 실행할 수 있음
- 기존 Scheduler의 작업을 강제로 종료시키는 것은 아님

그렇다면 두 서버에서 동시에 작업 수행가능
lockAtMostFor을 엄청 길게 설정한다면?
- ServerA가 작업 도중 장애로 종료되면 Lock이 정상적으로 해제안될수도 있고... 복구 지연


lockAtMostFor 산정기준
- 재시도 대상 DB조회 시간 + 만료 작업 상태 갱신 시간 + Batch전체 SQS발행 시간 + Batch전체 DB갱신 시간 + 여유시간 ...

Lock을 적용하는 범위
1. Scheduler 전체에 Lock
   - 하나의 서버만 Scheduler 전체 실행
   - API서버가 늘어나도 처리량 동일
2. 재발행 작업에만 Lock
   - 실제 SQS 중복 발행이 발생할 수 있는 구간만 보호
   - 상태변경과 재발행 사이의 동시성. ..