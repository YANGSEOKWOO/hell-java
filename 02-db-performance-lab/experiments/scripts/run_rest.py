"""실험 04~10 순차 실행기. 사용: python3 run_rest.py [시작 실험 번호]"""
import json, re, subprocess, sys, time, traceback
from pathlib import Path
import lab
import load_data

SCRIPTS = Path(__file__).parent
K6_RANDOM = lab.K6DIR / "03-mysql-random-pk.js"
URI = "/records/{id}"
VUS = [10, 100, 500]
SIZES = [1000, 10000, 100000, 1000000]
MIB = 2**20
BASE_POOL = 10  # 후속 실험 기준 pool (run_flow가 실험 05 후보로 바꿈)


class CommonEnvError(Exception):
    pass


# ---------------------------------------------------------------- 환경 제어
def app(cmd, pool=None):
    args = [str(SCRIPTS / "app.sh"), cmd] + ([str(pool)] if pool else [])
    r = subprocess.run(args, capture_output=True, text=True)
    lab.log(f"app {cmd} {pool or ''}: {r.stdout.strip()}")
    return r.returncode == 0


def wait_mysql(timeout=180):
    t = time.time()
    while time.time() - t < timeout:
        r = lab.sh(["docker", "exec", lab.CONTAINER, "mysqladmin", "-uroot", "-proot", "ping"])
        if "alive" in r.stdout:
            return True
        time.sleep(2)
    return False


def app_health():
    r = lab.sh(["curl", "-s", "localhost:8080/actuator/health"])
    return '"status":"UP"' in r.stdout


def ensure_common_env():
    """공통 환경(앱·DB 연결) 확인. 복구 실패 시 CommonEnvError."""
    st = json.loads(lab.sh(["docker", "inspect", lab.CONTAINER]).stdout)[0]["State"]
    if st["Status"] != "running":
        lab.sh(["docker", "start", lab.CONTAINER])
    if not wait_mysql():
        raise CommonEnvError("MySQL 응답 없음")
    for _ in range(30):
        if app_health():
            break
        time.sleep(2)
    else:
        app("stop"); app("start", BASE_POOL)
        if not app_health():
            raise CommonEnvError("Spring Boot health UP 실패")
    ids = json.loads((lab.EXP / "04-large-dataset/sql/ids-1000000.json").read_text()) \
        if (lab.EXP / "04-large-dataset/sql/ids-1000000.json").exists() else None
    probe = ids[0] if ids else "0SETS8318NWWK"
    r = lab.sh(["curl", "-s", "-o", "/dev/null", "-w", "%{http_code}", f"localhost:8080/records/{probe}"])
    if r.stdout != "200":
        raise CommonEnvError(f"GET /records/{probe} -> {r.stdout}")


def docker_update(**kw):
    args = ["docker", "update"]
    for k, v in kw.items():
        args += [f"--{k.replace('_', '-')}", str(v)]
    args.append(lab.CONTAINER)
    r = lab.sh(args)
    lab.log(f"{' '.join(args)} -> rc={r.returncode} {r.stderr.strip()[:200]}")
    return r


def restore_baseline():
    """기준 환경 복원: CPU 2, Mem 2GiB(swap 없음), BP 128MiB, Pool BASE_POOL."""
    docker_update(cpus=2, memory="2g", memory_swap="2g")
    st = json.loads(lab.sh(["docker", "inspect", lab.CONTAINER]).stdout)[0]["State"]
    if st["Status"] != "running":
        lab.sh(["docker", "start", lab.CONTAINER])
        wait_mysql()
    cfg = lab.actual_config()
    if cfg["innodb_buffer_pool_size"] != 128 * MIB:
        lab.mysql("SET GLOBAL innodb_buffer_pool_size = 134217728")
    if cfg["hikari_max"] != BASE_POOL or cfg["hikari_min"] != BASE_POOL:
        app("stop"); app("start", BASE_POOL)
    return lab.actual_config()


def write_doc(exp, env_body, summary_body):
    cfg = lab.actual_config()
    (exp.dir / "environment.md").write_text(env_body + "\n" + lab.common_env_md(cfg))
    (exp.dir / "summary.md").write_text(summary_body)


def size_table(dir_):
    lines = ["| 데이터 건수 | 실제 COUNT | data_length MiB | index_length MiB | PRIMARY MiB | idx_records_category MiB | 파일 크기 MiB | 적재 시간 s |",
             "|---:|---:|---:|---:|---:|---:|---:|---:|"]
    for n in SIZES:
        p = dir_ / f"sql/table-size-{n}.json"
        if not p.exists():
            continue
        s = json.loads(p.read_text())
        ix = s["index_sizes_bytes"]
        lines.append(f"| {n:,} | {s['count']:,} | {s['data_length'] / MIB:.2f} | {s['index_length'] / MIB:.2f} | "
                     f"{ix.get('PRIMARY', 0) / MIB:.2f} | {ix.get('idx_records_category', 0) / MIB:.2f} | "
                     f"{(s['tablespace_file_size'] or 0) / MIB:.2f} | {s.get('load', {}).get('seconds', '-')} |")
    return "\n".join(lines)


def ids_file(n):
    return lab.EXP / f"04-large-dataset/sql/ids-{n}.json"


# ---------------------------------------------------------------- 실험 04
def exp04():
    name = "04-large-dataset"
    ex = lab.Experiment(name, URI)
    try:
        for n in SIZES:
            lab.log(f"{name}: load to {n}")
            ld = load_data.load(n)
            cnt = load_data.export_ids(ids_file(n))
            sizes = lab.table_sizes()
            sizes["load"] = ld
            sizes["exp04_rows"] = cnt
            (ex.dir / f"sql/table-size-{n}.json").write_text(json.dumps(sizes, indent=2))
            lab.log(f"  loaded {ld} sizes data={sizes['data_length']} idx={sizes['index_length']}")
            ex.last_end = time.time()  # 적재 뒤 30초 휴식
            for mode in ["same", "random"]:
                ex.run_condition(f"n{n}-{mode}", K6_RANDOM, {"ID_FILE": ids_file(n), "MODE": mode}, VUS,
                                 extra={"rows": n, "mode": mode})
        dist = lab.mysql("SELECT category, COUNT(*) FROM records WHERE title LIKE 'exp04-%' "
                         "AND category IN ('rare','common','c07') GROUP BY category")
        (ex.dir / "sql/category-distribution.tsv").write_text(dist)
        ex.close()
        write_doc(ex, f"""# 실험 04 환경 — 대량 데이터 및 랜덤 PK 조회

- 대상: `GET /records/{{id}}` (`k6/03-mysql-random-pk.js`), VU 10·100·500
- 데이터 규모: 1,000 → 10,000 → 100,000 → 1,000,000건 누적 적재 (`scripts/load_data.py`)
  - 실험 데이터 식별: `title LIKE 'exp04-%'`. 실험 03 시드 1건(category `exp03`)이 함께 있어요
  - PK: 앱과 같은 TSID 형식(2020-01-01 기준 ms << 22 | 22bit). 1,000행마다 ms 1 증가
  - 적재: 1,000행 multi-row INSERT를 `docker exec -i mysql`로 전송. 적재 시간은 측정에서 제외했고, 적재 후 30초 쉬었어요
  - content 500자, category 분포는 `load_data.py` 머리말 참고
- 조회 패턴
  - same: ID 목록의 첫 ID 하나만 반복 조회
  - random: seed 42로 섞은 전체 ID 목록(`sql/ids-{{N}}.json`)을 VU마다 다른 오프셋(`(VU-1)*7919 + ITER`)에서 순서대로 조회
- 각 조건마다 warm-up(VU 10, 30초)을 새로 했어요. 같은 데이터 규모의 same → random 순서예요
- Buffer Pool Hit Ratio는 각 VU 구간 Delta 기준이에요
""", "# 실험 04 결과 — 대량 데이터 및 랜덤 PK 조회\n\n## 데이터 규모별 테이블·인덱스 크기\n\n"
            + size_table(ex.dir) + "\n\n조건 이름: `n{건수}-{same|random}`\n\n" + lab.standard_tables(ex.rows))
        return "COMPLETED", f"{len(ex.rows)}개 측정"
    finally:
        ex.close()


# ---------------------------------------------------------------- 실험 05
def exp05():
    name = "05-connection-pool"
    ex = lab.Experiment(name, URI)
    ids = ids_file(1000000)
    try:
        for pool in [1, 5, 10, 20, 50]:
            app("stop")
            if not app("start", pool):
                raise CommonEnvError(f"pool {pool} 앱 기동 실패")
            time.sleep(3)
            cfg = lab.actual_config()
            if cfg["hikari_max"] != pool or cfg["hikari_min"] != pool:
                raise RuntimeError(f"pool 적용 실패: {cfg}")
            lab.log(f"{name}: pool {pool} 적용 확인 {cfg['hikari_max']}/{cfg['hikari_min']}")
            ex.last_end = time.time()
            ex.run_condition(f"pool-{pool}", K6_RANDOM, {"ID_FILE": ids, "MODE": "random"}, VUS, extra={"pool": pool})
        ex.close()
        app("stop"); app("start", 10)
        write_doc(ex, """# 실험 05 환경 — HikariCP Connection Pool 크기

- 독립변수: `maximum-pool-size` = `minimum-idle` = 1, 5, 10, 20, 50
- 적용 방법: `application.yaml`은 그대로 두고 CLI 인자 `--spring.datasource.hikari.maximum-pool-size=N --spring.datasource.hikari.minimum-idle=N`로 앱을 재기동했어요
- 적용 확인: 재기동 후 `hikaricp_connections_max`, `hikaricp_connections_min` 메트릭 (`sql/pool-N-config.json`)
- 고정: MySQL CPU 2, Memory 2GiB, Buffer Pool 128MiB, 데이터 1,000,000건, random PK 패턴(`04-large-dataset/sql/ids-1000000.json`)
- 실험 후 pool 10으로 재기동해 복원했어요
""", "# 실험 05 결과 — HikariCP Connection Pool 크기\n\n조건 이름: `pool-{크기}`\n\n" + lab.standard_tables(ex.rows))
        return "COMPLETED", f"{len(ex.rows)}개 측정"
    finally:
        ex.close()
        if lab.actual_config()["hikari_max"] != 10:
            app("stop"); app("start", 10)


# ---------------------------------------------------------------- 실험 06
def exp06():
    name = "06-db-cpu"
    ex = lab.Experiment(name, URI)
    ids = ids_file(1000000)
    try:
        for cpus in [0.5, 1, 2, 4]:
            docker_update(cpus=cpus)
            cfg = lab.actual_config()
            if cfg["mysql_cpus"] != cpus:
                raise RuntimeError(f"CPU 적용 실패: {cfg}")
            ex.run_condition(f"cpu-{cpus}", K6_RANDOM, {"ID_FILE": ids, "MODE": "random"}, VUS, extra={"cpus": cpus})
        ex.close()
        write_doc(ex, f"""# 실험 06 환경 — MySQL CPU 제한

- 독립변수: `docker update --cpus` = 0.5, 1, 2, 4 (실행 중 적용, 재시작 없음)
- 적용 확인: `docker inspect` HostConfig.NanoCpus (`sql/cpu-N-config.json`)
- 고정: Memory 2GiB, Pool {BASE_POOL}(minimum-idle 동일, 실험 05 후보), Buffer Pool 128MiB, 데이터 1,000,000건, random PK 패턴
- Docker CPU%는 100% = 1코어 기준이고, `CPU% of limit`는 그 값을 CPU 제한으로 나눈 값이에요
- Throttling: Docker stats `cpu_stats.throttling_data`의 구간 증가량
- 실험 후 `--cpus 2`로 복원했어요
""", "# 실험 06 결과 — MySQL CPU 제한\n\n조건 이름: `cpu-{코어}`\n\n" + lab.standard_tables(ex.rows))
        return "COMPLETED", f"{len(ex.rows)}개 측정"
    finally:
        ex.close()
        docker_update(cpus=2)


# ---------------------------------------------------------------- 실험 07
def exp07():
    name = "07-db-memory"
    ex = lab.Experiment(name, URI)
    ids = ids_file(1000000)
    failures = []
    try:
        for label, val in [("512m", "512m"), ("1g", "1g"), ("2g", "2g"), ("4g", "4g")]:
            before = json.loads(lab.sh(["docker", "inspect", lab.CONTAINER]).stdout)[0]
            r = docker_update(memory=val, memory_swap=val)
            time.sleep(5)
            ins = json.loads(lab.sh(["docker", "inspect", lab.CONTAINER]).stdout)[0]
            state = ins["State"]
            info = {"label": label, "update_rc": r.returncode, "update_stderr": r.stderr.strip(),
                    "state": state["Status"], "oom_killed": state.get("OOMKilled"),
                    "restart_count": ins.get("RestartCount"), "memory": ins["HostConfig"]["Memory"]}
            (ex.dir / f"sql/mem-{label}-apply.json").write_text(json.dumps(info, indent=2))
            if r.returncode != 0 or state["Status"] != "running":
                failures.append(info)
                lab.log(f"{name}: {label} 적용 실패 {info}")
                docker_update(memory="2g", memory_swap="2g")
                if state["Status"] != "running":
                    lab.sh(["docker", "start", lab.CONTAINER]); wait_mysql()
                ensure_common_env()
                continue
            try:
                ex.run_condition(f"mem-{label}", K6_RANDOM, {"ID_FILE": ids, "MODE": "random"}, VUS,
                                 extra={"memory": label})
            except Exception as e2:
                failures.append({"label": label, "error": repr(e2)})
            ins = json.loads(lab.sh(["docker", "inspect", lab.CONTAINER]).stdout)[0]
            if ins["State"]["Status"] != "running" or ins["State"].get("OOMKilled"):
                failures.append({"label": label, "after_state": ins["State"]})
                docker_update(memory="2g", memory_swap="2g")
                lab.sh(["docker", "start", lab.CONTAINER]); wait_mysql(); ensure_common_env()
        ex.close()
        (ex.dir / "sql/failures.json").write_text(json.dumps(failures, indent=2, ensure_ascii=False))
        write_doc(ex, f"""# 실험 07 환경 — MySQL Memory 제한

- 독립변수: `docker update --memory X --memory-swap X` = 512MiB, 1GiB, 2GiB, 4GiB (실행 중 적용)
- Swap 정책: 모든 조건에서 memory-swap = memory (swap 없음), 기준과 같아요
- 적용 확인: `sql/mem-*-apply.json` (update 결과, 컨테이너 상태, OOMKilled)
- OOM 지표: Docker stats `memory_stats.stats.oom`(있을 때), `docker inspect` State.OOMKilled
- 고정: CPU 2, Pool {BASE_POOL}(minimum-idle 동일, 실험 05 후보), Buffer Pool 128MiB, 데이터 1,000,000건, random PK 패턴
- 실험 후 2GiB로 복원했어요
""", "# 실험 07 결과 — MySQL Memory 제한\n\n조건 이름: `mem-{크기}`\n\n" + lab.standard_tables(ex.rows)
            + "\n## 적용 실패·OOM\n\n```json\n" + json.dumps(failures, indent=2, ensure_ascii=False) + "\n```\n")
        return ("COMPLETED", f"{len(ex.rows)}개 측정, 실패 {len(failures)}건") if ex.rows else ("FAILED", "측정 없음")
    finally:
        ex.close()
        docker_update(memory="2g", memory_swap="2g")


# ---------------------------------------------------------------- 실험 08
def restart_mysql():
    lab.sh(["docker", "restart", lab.CONTAINER])
    if not wait_mysql():
        raise CommonEnvError("MySQL 재시작 후 응답 없음")
    for _ in range(60):
        r = lab.mysql("SHOW STATUS LIKE 'Innodb_buffer_pool_load_status'")
        if "not started" in r or "completed" in r.lower() or "Loading" not in r:
            break
        time.sleep(2)
    for _ in range(30):
        if app_health():
            return
        time.sleep(2)


def exp08(sizes=(128, 256, 512, 1024)):
    name = "08-buffer-pool"
    ex = lab.Experiment(name, URI)
    ids = ids_file(1000000)
    try:
        # load_at_startup은 PERSIST 불가(non persistent read only). 대신 덤프 파일 이름을 없는 파일로 바꾸고
        # 종료 시 덤프를 끄면 재시작 때 불러올 덤프가 없어 모든 조건이 빈 Buffer Pool에서 시작해요. 기존 ib_buffer_pool 파일은 건드리지 않아요.
        lab.mysql("SET PERSIST innodb_buffer_pool_dump_at_shutdown = OFF")
        lab.mysql("SET PERSIST innodb_buffer_pool_filename = 'ib_buffer_pool_exp08_none'")
        for mib in sizes:
            lab.mysql(f"SET PERSIST innodb_buffer_pool_size = {mib * MIB}")
            restart_mysql()
            ensure_common_env()
            bp = int(lab.mysql("SELECT @@innodb_buffer_pool_size").strip())
            st = lab.mysql_status()
            info = {"requested": mib * MIB, "actual": bp, "after_restart_status": st,
                    "load_at_startup": lab.mysql("SELECT @@innodb_buffer_pool_load_at_startup").strip(),
                    "buffer_pool_filename": lab.mysql("SELECT @@innodb_buffer_pool_filename").strip(),
                    "dump_at_shutdown": lab.mysql("SELECT @@innodb_buffer_pool_dump_at_shutdown").strip(),
                    "load_status": lab.mysql("SHOW STATUS LIKE 'Innodb_buffer_pool_load_status'").strip()}
            info["instances"] = lab.mysql("SELECT @@innodb_buffer_pool_instances").strip()
            info["chunk_size"] = lab.mysql("SELECT @@innodb_buffer_pool_chunk_size").strip()
            # MySQL은 chunk_size×instances 배수로 올림해요(1GiB 요청 → 1152MiB 관측). 요청값 이상 1.25배 미만이면 적용으로 보고 기록해요.
            if not (mib * MIB <= bp < mib * MIB * 1.25):
                raise RuntimeError(f"BP 적용 실패: {info}")
            if bp != mib * MIB:
                info["rounded_by_mysql"] = True
            ex.last_end = time.time()
            ex.run_condition(f"bp-{mib}m", K6_RANDOM, {"ID_FILE": ids, "MODE": "random"}, VUS, extra={"bp_mib": mib})
            warm = json.loads((ex.dir / f"k6/bp-{mib}m-warmup-vu-10.json").read_text())["metrics"]["http_reqs"]["count"]
            info["warmup_requests"] = warm
            (ex.dir / f"sql/bp-{mib}m-apply.json").write_text(json.dumps(info, indent=2))
        ex.close()
        write_doc(ex, f"""# 실험 08 환경 — InnoDB Buffer Pool 크기

- 독립변수: `innodb_buffer_pool_size` = 128, 256, 512, 1024 MiB
- 적용 방법: `SET PERSIST innodb_buffer_pool_size` 후 `docker restart lab-mysql`
- 캐시 예열 절차(모든 조건 동일): MySQL 재시작으로 Buffer Pool을 비운 뒤 random PK warm-up(VU 10, 30초)
  - 재시작 때 이전 덤프가 다시 올라오지 않도록 실험 동안만 `innodb_buffer_pool_filename='ib_buffer_pool_exp08_none'`(없는 파일), `innodb_buffer_pool_dump_at_shutdown=OFF`를 PERSIST로 두었어요
  - 첫 시도는 `SET PERSIST_ONLY innodb_buffer_pool_load_at_startup`이 ERROR 1238(non persistent read only)로 실패했어요. 로그는 `attempt1-failed/`에 있어요
  - 예열 직후 상태는 각 조건 VU 10 측정의 `mysql/*.json` pre_snapshot(`Innodb_buffer_pool_pages_data`)에 있어요
- 적용 확인: `sql/bp-*-apply.json` (요청값, 실제값, warm-up 요청 수)
- 실제 데이터 크기: `04-large-dataset/summary.md`의 1,000,000건 행
- 고정: CPU 2, Memory 2GiB, Pool {BASE_POOL}(minimum-idle 동일, 실험 05 후보), 데이터 1,000,000건, random PK 패턴
- 실험 후 `RESET PERSIST`로 세 설정을 지우고 재시작해 128MiB, 기본 덤프 파일·dump_at_shutdown=ON으로 복원했어요
""", "# 실험 08 결과 — InnoDB Buffer Pool 크기\n\n조건 이름: `bp-{MiB}m`. 1024MiB 요청은 MySQL이 1152MiB로 올림 적용했어요(`sql/bp-1024m-apply.json`).\n128·256·512MiB는 2차 시도, 1024MiB는 3차 시도에서 측정했어요(2차 시도 1024MiB 실패 로그: `attempt2-1024m-failed/`).\n\n" + lab.standard_tables(ex.rows))
        return "COMPLETED", f"{len(ex.rows)}개 측정"
    finally:
        ex.close()
        for v in ["innodb_buffer_pool_size", "innodb_buffer_pool_dump_at_shutdown", "innodb_buffer_pool_filename"]:
            try:
                lab.mysql(f"RESET PERSIST IF EXISTS {v}")
            except Exception as e:
                lab.log(f"RESET PERSIST {v} 실패 {e}")
        restart_mysql()
        lab.log(f"BP 복원: {lab.mysql('SELECT @@innodb_buffer_pool_size, @@innodb_buffer_pool_filename, @@innodb_buffer_pool_dump_at_shutdown').strip()}")


# ---------------------------------------------------------------- 실험 09
def exp09():
    name = "09-disk-io"
    d = lab.EXP / name
    for sub in ["k6", "prometheus", "mysql", "docker", "sql"]:
        (d / sub).mkdir(parents=True, exist_ok=True)
    res = {}
    dd = "dd if=/dev/zero of=/var/tmp/ddtest bs=1M count=64 oflag=direct 2>&1 | tail -1; rm -f /var/tmp/ddtest"
    for label, extra in [("no-limit", []), ("write-bps-8mb", ["--device-write-bps", "/dev/vda:8mb"])]:
        r = lab.sh(["docker", "run", "--rm", "--entrypoint", "sh", *extra, "mysql:8.4", "-c", dd])
        res[label] = {"rc": r.returncode, "stdout": r.stdout.strip(), "stderr": r.stderr.strip()[-300:]}
    upd = lab.sh(["docker", "update", "--help"]).stdout
    res["docker_update_supports_blkio_device"] = "device-write-bps" in upd or "device-read-bps" in upd
    res["docker_update_blkio_options"] = [l.strip() for l in upd.splitlines() if "blkio" in l]
    (d / "sql/io-limit-probe.json").write_text(json.dumps(res, indent=2, ensure_ascii=False))
    (d / "environment.md").write_text(f"""# 실험 09 환경 — Disk I/O 제한 지원 확인

- 확인 방법: 임시 컨테이너(`mysql:8.4` 이미지, `--rm`)에서 `dd ... oflag=direct` 64MiB 쓰기를 제한 없음 / `--device-write-bps /dev/vda:8mb`로 비교
- `lab-mysql`과 호스트 디스크 설정은 건드리지 않았어요
- 결과 원본: `sql/io-limit-probe.json`
""")
    (d / "summary.md").write_text(f"""# 실험 09 결과 — Disk I/O 제한

상태: **SKIPPED**

## 지원 확인 결과

| 항목 | 결과 |
|---|---|
| 제한 없음 dd | `{res['no-limit']['stdout']}` |
| `--device-write-bps /dev/vda:8mb` dd | `{res['write-bps-8mb']['stdout'] or res['write-bps-8mb']['stderr']}` |
| `docker update`의 장치별 I/O 제한 옵션 | {'있음' if res['docker_update_supports_blkio_device'] else '없음'} (blkio 관련: {', '.join(res['docker_update_blkio_options']) or '없음'}) |

## SKIPPED 사유

- 장치별 IOPS/Bandwidth 제한(`--device-read-bps`, `--device-read-iops` 등)은 `docker run`/`create` 시점에만 줄 수 있어요. `docker update`로는 실행 중인 `lab-mysql`에 적용할 수 없어요.
- 적용하려면 `lab-mysql`을 다시 만들어야 해요. 이 컨테이너는 db_study compose 프로젝트 소속이라, 다시 만드는 작업은 안전 범위를 넘는다고 판단했어요.
- 위 임시 컨테이너 결과는 Docker Desktop VM 안에서 제한이 동작하는지에 대한 참고 자료예요. MySQL 워크로드에서의 측정은 하지 않았어요.
""")
    return "SKIPPED", "실행 중 컨테이너에 장치 I/O 제한 적용 불가 (재생성 필요)"


# ---------------------------------------------------------------- 실험 10
SELECTS = {"all": "*", "id_cat": "id, category", "id_cat_title": "id, category, title"}
CATS = {"rare": "rare", "c07": "c07", "common": "common"}
CONC = 10


def root_time_ms(analyze):
    m = re.search(r"actual time=[\d.]+\.\.([\d.]+)", analyze)
    return float(m.group(1)) if m else None


def bench(ex, cond, sql, k):
    """동시 CONC개 mysql 클라이언트가 각 k회 실행. 벽시계 시간과 자원 지표 수집."""
    pre = lab.mysql_status()
    procs = []
    s = time.time()
    for _ in range(CONC):
        p = subprocess.Popen(["docker", "exec", "-i", lab.CONTAINER, "mysql", "-ulab", "-plab", "performance_lab"],
                             stdin=subprocess.PIPE, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, text=True)
        procs.append(p)
    for p in procs:
        p.stdin.write((sql + ";\n") * k)
        p.stdin.close()
    errs = [p.stderr.read() for p in procs]
    rcs = [p.wait() for p in procs]
    e = time.time()
    post = lab.mysql_status()
    pv, qv = pre["values"], post["values"]
    delta = {kk: qv[kk] - pv[kk] for kk in lab.MYSQL_COUNTERS}
    ds = [x for x in ex.dstats.samples if s <= x["ts"] <= e + 1]
    ms = [x for x in ex.poller.samples if s <= x["ts"] <= e + 1]
    (ex.dir / f"docker/{cond}.json").write_text(json.dumps({"condition": cond, "samples": ds}, indent=2))
    (ex.dir / f"mysql/{cond}.json").write_text(json.dumps({"condition": cond, "pre_snapshot": pre, "post_snapshot": post,
                                                          "counter_delta": delta, "samples": ms}, indent=2))
    total = CONC * k
    el = e - s
    return {"queries": total, "elapsed_s": round(el, 3), "qps": round(total / el, 2),
            "mean_latency_ms": round(el * CONC / total * 1000, 3), "client_rc": rcs,
            "client_errors": [x.strip()[-200:] for x in errs if x.strip() and "Warning" not in x],
            "mysql": lab.summarize_mysql(delta, ms, post), "docker": lab.summarize_docker(ds, 2.0)}


def exp10():
    name = "10-index-explain"
    ex = lab.Experiment(name, "none")
    rows = []
    try:
        dist = lab.mysql("SELECT category, COUNT(*) FROM records GROUP BY category ORDER BY COUNT(*) DESC")
        (ex.dir / "sql/category-distribution.tsv").write_text(dist)
        total = int(lab.mysql("SELECT COUNT(*) FROM records").strip())
        states = [
            ("single", []),
            ("none", ["ALTER TABLE records DROP INDEX idx_records_category"]),
            ("composite", ["ALTER TABLE records ADD INDEX idx_exp10_category_title (category, title)"]),
        ]
        for state, ddl in states:
            for q in ddl:
                t = time.time(); lab.mysql(q); lab.log(f"{name}: {q} ({time.time() - t:.1f}s)")
            sizes = lab.table_sizes()
            (ex.dir / f"sql/index-{state}-table-size.json").write_text(json.dumps(sizes, indent=2))
            (ex.dir / f"sql/index-{state}-show-index.tsv").write_text(lab.mysql("SHOW INDEX FROM records"))
            for sk, sel in SELECTS.items():
                for ck, cat in CATS.items():
                    cond = f"{state}-{sk}-{ck}"
                    full = f"SELECT {sel} FROM records WHERE category = '{cat}'"
                    lim = full + " LIMIT 100"
                    explain = lab.mysql(f"EXPLAIN {full}")
                    explain_json = lab.mysql(f"EXPLAIN FORMAT=JSON {full}")
                    analyze = lab.mysql(f"EXPLAIN ANALYZE {full}")
                    analyze_lim = lab.mysql(f"EXPLAIN ANALYZE {lim}")
                    returned = int(lab.mysql(f"SELECT COUNT(*) FROM ({full}) t").strip())
                    t = time.time()
                    lab.sh(["docker", "exec", lab.CONTAINER, "sh", "-c",
                            f"mysql -ulab -plab -N -B performance_lab -e \"{full}\" > /dev/null"])
                    full_wall = time.time() - t
                    tl = root_time_ms(analyze_lim) or 1.0
                    k = max(3, min(2000, int(3000 / tl)))  # 동시 10개에서 약 15초 목표
                    b = bench(ex, cond, lim, k)
                    (ex.dir / f"sql/{cond}.txt").write_text(
                        f"-- {full}\n\n## EXPLAIN\n{explain}\n## EXPLAIN FORMAT=JSON\n{explain_json}\n"
                        f"## EXPLAIN ANALYZE (전체)\n{analyze}\n## EXPLAIN ANALYZE (LIMIT 100)\n{analyze_lim}\n")
                    ecols = explain.strip().split("\t")
                    row = {"condition": cond, "index_state": state, "select": sel, "category": cat,
                           "returned_rows": returned, "selectivity": round(returned / total, 6),
                           "explain_type": ecols[4] if len(ecols) > 4 else None,
                           "explain_key": ecols[6] if len(ecols) > 6 else None,
                           "explain_rows": ecols[9] if len(ecols) > 9 else None,
                           "explain_extra": ecols[11] if len(ecols) > 11 else None,
                           "analyze_ms_full": root_time_ms(analyze), "analyze_ms_limit100": tl,
                           "full_query_wall_s": round(full_wall, 3), "bench_limit100": b,
                           "index_sizes": sizes["index_sizes_bytes"]}
                    rows.append(row)
                    (ex.dir / "summary-rows.json").write_text(json.dumps(rows, indent=2, ensure_ascii=False))
                    lab.log(f"  {cond}: type={row['explain_type']} key={row['explain_key']} "
                            f"full={row['analyze_ms_full']}ms qps={b['qps']}")
        ex.close()
        write10(ex, rows, total)
        return "COMPLETED", f"{len(rows)}개 조건 (SQL 전용, HTTP 부하는 API 없음)"
    finally:
        ex.close()
        restore_indexes()


def restore_indexes():
    idx = lab.mysql("SELECT DISTINCT index_name FROM information_schema.statistics WHERE table_schema='performance_lab' "
                    "AND table_name='records'").split()
    if "idx_exp10_category_title" in idx:
        lab.mysql("ALTER TABLE records DROP INDEX idx_exp10_category_title")
    if "idx_records_category" not in idx:
        lab.mysql("ALTER TABLE records ADD INDEX idx_records_category (category)")
    lab.log(f"인덱스 복원: {lab.mysql('SHOW INDEX FROM records').count(chr(10))}행")


def write10(ex, rows, total):
    lines = ["# 실험 10 결과 — Index 및 EXPLAIN 비교 (SQL 전용)", "",
             f"- 데이터: records {total:,}건. 선택도: rare ≈ 0.01%, c07 ≈ 1%, common ≈ 50%",
             f"- 부하: 동시 {CONC}개 mysql 클라이언트가 `LIMIT 100` 쿼리를 반복 실행 (반환 건수 통제)",
             "- 전체 결과 쿼리는 EXPLAIN ANALYZE와 단일 실행 시간으로만 비교했어요",
             "- HTTP RPS/Latency: 기존 API에 category 조회 엔드포인트가 없어 측정하지 않았어요 (비즈니스 로직 변경 금지)",
             "", "## 인덱스 크기 (MiB)", "", "| 인덱스 상태 | 인덱스별 크기 |", "|---|---|"]
    for st in ["single", "none", "composite"]:
        p = ex.dir / f"sql/index-{st}-table-size.json"
        if p.exists():
            s = json.loads(p.read_text())["index_sizes_bytes"]
            lines.append(f"| {st} | " + ", ".join(f"{k} {v / MIB:.2f}" for k, v in s.items()) + " |")
    lines += ["", "## 실행 계획과 실행 시간", "",
              "| 인덱스 | SELECT | category | 반환 행 | type | key | 예상 rows | Extra | ANALYZE 전체 ms | 단일 실행 s | ANALYZE LIMIT100 ms |",
              "|---|---|---|---:|---|---|---:|---|---:|---:|---:|"]
    for r in rows:
        lines.append(f"| {r['index_state']} | `{r['select']}` | {r['category']} | {r['returned_rows']:,} | {r['explain_type']} | "
                     f"{r['explain_key']} | {r['explain_rows']} | {r['explain_extra']} | {r['analyze_ms_full']} | "
                     f"{r['full_query_wall_s']} | {r['analyze_ms_limit100']} |")
    lines += ["", "## LIMIT 100 동시 부하 (10 클라이언트)", "",
              "| 인덱스 | SELECT | category | 쿼리 수 | QPS | 평균 지연 ms | Docker CPU% avg | ΔRows_read | BP Hit | ΔData reads | Blk read MiB |",
              "|---|---|---|---:|---:|---:|---:|---:|---:|---:|---:|"]
    for r in rows:
        b = r["bench_limit100"]; m = b["mysql"]; d = b["docker"]
        lines.append(f"| {r['index_state']} | `{r['select']}` | {r['category']} | {b['queries']:,} | {b['qps']:,} | "
                     f"{b['mean_latency_ms']} | {d.get('cpu_pct_avg')} | {m['delta'].get('Innodb_rows_read'):,} | "
                     f"{m.get('bp_hit_ratio')} | {m['delta'].get('Innodb_data_reads'):,} | {d.get('blk_read_delta_mib')} |")
    lines += ["", "- 예상 rows는 EXPLAIN 추정치, 실제 탐색 행 수는 `sql/{조건}.txt`의 EXPLAIN ANALYZE `rows=`와 ΔRows_read를 보세요.",
              "- 평균 지연 = 경과 시간 × 동시 클라이언트 수 ÷ 쿼리 수 (클라이언트 측 근사값)",
              "- 부하 쿼리 수는 LIMIT 100 단일 실행 시간으로 정해서 조건마다 달라요", ""]
    (ex.dir / "summary.md").write_text("\n".join(lines))
    (ex.dir / "environment.md").write_text("""# 실험 10 환경 — Index 및 EXPLAIN 비교

- 데이터: 실험 04에서 적재한 1,000,000건 + 시드 1건
- 인덱스 상태 순서: single(기존 `idx_records_category(category)`) → none(삭제) → composite(`idx_exp10_category_title(category, title)` 추가)
- 실험 후 composite 인덱스를 지우고 `idx_records_category`를 다시 만들어 시작 전 상태로 복원했어요
- 조건: SELECT `*` / `id, category` / `id, category, title` × category `rare` / `c07` / `common`
- 수집: EXPLAIN, EXPLAIN FORMAT=JSON, EXPLAIN ANALYZE(전체·LIMIT 100), 반환 행 수, 단일 실행 시간, 동시 부하 QPS, Docker CPU·Block I/O, MySQL 구간 Delta
- 측정 순서상 앞 조건이 Buffer Pool을 데워 둔 상태에서 다음 조건을 측정했어요 (조건별 콜드 스타트 아님)
- k6/prometheus 폴더는 비어 있어요. HTTP 부하를 하지 않았기 때문이에요
""" + "\n" + lab.common_env_md(lab.actual_config()))


# ---------------------------------------------------------------- main
EXPS = [("04-large-dataset", exp04), ("05-connection-pool", exp05), ("06-db-cpu", exp06),
        ("07-db-memory", exp07), ("08-buffer-pool", exp08), ("09-disk-io", exp09), ("10-index-explain", exp10)]


def main(start=4):
    dp = lab.EXP / "logs/durations.json"
    times = json.loads(dp.read_text()) if dp.exists() else {}
    for name, fn in EXPS:
        if int(name[:2]) < start:
            continue
        try:
            ensure_common_env()
        except CommonEnvError as e:
            lab.set_status(name, "FAILED", f"공통 환경 문제로 중단: {e}")
            lab.log(f"공통 환경 문제로 후속 실험 중단: {e}")
            break
        lab.set_status(name, "RUNNING")
        t = time.time()
        try:
            st, note = fn()
            lab.set_status(name, st, note)
        except CommonEnvError as e:
            (lab.EXP / name / "failure.log").write_text(traceback.format_exc())
            lab.set_status(name, "FAILED", f"공통 환경: {e}")
            break
        except Exception as e:
            (lab.EXP / name).mkdir(exist_ok=True)
            (lab.EXP / name / "failure.log").write_text(traceback.format_exc())
            lab.set_status(name, "FAILED", repr(e)[:200])
            lab.log(f"{name} 실패: {e}")
        times[name] = round(time.time() - t)
        try:
            restore_baseline()
        except Exception as e:
            lab.log(f"기준 복원 실패: {e}")
        (lab.EXP / "logs/durations.json").write_text(json.dumps(times, indent=2))
    lab.log(f"전체 종료 {times}")


if __name__ == "__main__":
    main(int(sys.argv[1]) if len(sys.argv) > 1 else 4)
