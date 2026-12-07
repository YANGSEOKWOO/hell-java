# 실험 09 결과 — Disk I/O 제한

상태: **SKIPPED**

## 지원 확인 결과

| 항목 | 결과 |
|---|---|
| 제한 없음 dd | `67108864 bytes (67 MB, 64 MiB) copied, 0.040665 s, 1.7 GB/s` |
| `--device-write-bps /dev/vda:8mb` dd | `67108864 bytes (67 MB, 64 MiB) copied, 7.97041 s, 8.4 MB/s` |
| `docker update`의 장치별 I/O 제한 옵션 | 없음 (blkio 관련: --blkio-weight uint16        Block IO (relative weight), between 10) |

## SKIPPED 사유

- 장치별 IOPS/Bandwidth 제한(`--device-read-bps`, `--device-read-iops` 등)은 `docker run`/`create` 시점에만 줄 수 있어요. `docker update`로는 실행 중인 `lab-mysql`에 적용할 수 없어요.
- 적용하려면 `lab-mysql`을 다시 만들어야 해요. 이 컨테이너는 db_study compose 프로젝트 소속이라, 다시 만드는 작업은 안전 범위를 넘는다고 판단했어요.
- 위 임시 컨테이너 결과는 Docker Desktop VM 안에서 제한이 동작하는지에 대한 참고 자료예요. MySQL 워크로드에서의 측정은 하지 않았어요.
