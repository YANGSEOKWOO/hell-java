# 실험 09 환경 — Disk I/O 제한 지원 확인

- 확인 방법: 임시 컨테이너(`mysql:8.4` 이미지, `--rm`)에서 `dd ... oflag=direct` 64MiB 쓰기를 제한 없음 / `--device-write-bps /dev/vda:8mb`로 비교
- `lab-mysql`과 호스트 디스크 설정은 건드리지 않았어요
- 결과 원본: `sql/io-limit-probe.json`
