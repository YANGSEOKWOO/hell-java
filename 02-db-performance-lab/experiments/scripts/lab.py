"""DB Performance Lab 공통 실험 하네스.

k6 실행 + Prometheus(1s query_range) + MySQL SHOW GLOBAL STATUS 폴링(1s 목표)
+ Docker Engine stats 스트림(약 1s) 수집, 조건별 원본 파일 저장, 요약 행 계산.
"""
import csv, json, math, subprocess, threading, time, urllib.parse, urllib.request
from datetime import datetime, timezone, timedelta
from pathlib import Path

ROOT = Path("/Users/swyang/Desktop/Project/hell-java/02-db-performance-lab")
EXP = ROOT / "experiments"
K6DIR = ROOT / "k6"
PROM = "http://localhost:9090"
DOCKER_SOCK = str(Path.home() / ".docker/run/docker.sock")
CONTAINER = "lab-mysql"
KST = timezone(timedelta(hours=9), "KST")
DURATION = 30
REST = 30
WARMUP_VU = 10
MYSQL_POLL_S = 1.0
STATUS_FILE = EXP / "execution-status.json"

MYSQL_VARS = [
    "Threads_connected", "Threads_running", "Max_used_connections", "Com_select",
    "Innodb_buffer_pool_read_requests", "Innodb_buffer_pool_reads",
    "Innodb_buffer_pool_pages_data", "Innodb_buffer_pool_pages_free", "Innodb_buffer_pool_pages_total",
    "Innodb_rows_read", "Innodb_data_reads", "Innodb_data_read", "Innodb_data_writes", "Innodb_data_written",
    "Innodb_row_lock_waits", "Innodb_row_lock_time", "Innodb_row_lock_current_waits",
    "Innodb_buffer_pool_wait_free", "Handler_read_key", "Handler_read_rnd_next", "Handler_read_next",
    "Questions",
]
MYSQL_COUNTERS = [
    "Com_select", "Innodb_buffer_pool_read_requests", "Innodb_buffer_pool_reads", "Innodb_rows_read",
    "Innodb_data_reads", "Innodb_data_read", "Innodb_data_writes", "Innodb_data_written",
    "Innodb_row_lock_waits", "Innodb_row_lock_time", "Innodb_buffer_pool_wait_free",
    "Handler_read_key", "Handler_read_rnd_next", "Handler_read_next", "Questions",
]


def prom_metrics(uri):
    return {
        "process_cpu_usage": "process_cpu_usage",
        "system_cpu_usage": "system_cpu_usage",
        "process_cpu_time_ns_total": "process_cpu_time_ns_total",
        "jvm_memory_used_bytes": "jvm_memory_used_bytes",
        "jvm_memory_committed_bytes": "jvm_memory_committed_bytes",
        "jvm_threads_live_threads": "jvm_threads_live_threads",
        "jvm_gc_pause_seconds_count": "jvm_gc_pause_seconds_count",
        "jvm_gc_pause_seconds_sum": "jvm_gc_pause_seconds_sum",
        "tomcat_threads_current_threads": "tomcat_threads_current_threads",
        "tomcat_threads_busy_threads": "tomcat_threads_busy_threads",
        "tomcat_threads_config_max_threads": "tomcat_threads_config_max_threads",
        "tomcat_connections_current_connections": "tomcat_connections_current_connections",
        "http_server_requests_seconds_count": f'http_server_requests_seconds_count{{uri="{uri}"}}',
        "http_server_requests_seconds_sum": f'http_server_requests_seconds_sum{{uri="{uri}"}}',
        "hikaricp_connections_active": "hikaricp_connections_active",
        "hikaricp_connections_idle": "hikaricp_connections_idle",
        "hikaricp_connections_pending": "hikaricp_connections_pending",
        "hikaricp_connections": "hikaricp_connections",
        "hikaricp_connections_max": "hikaricp_connections_max",
        "hikaricp_connections_min": "hikaricp_connections_min",
        "hikaricp_connections_acquire_seconds_count": "hikaricp_connections_acquire_seconds_count",
        "hikaricp_connections_acquire_seconds_sum": "hikaricp_connections_acquire_seconds_sum",
        "hikaricp_connections_acquire_seconds_max": "hikaricp_connections_acquire_seconds_max",
        "hikaricp_connections_usage_seconds_count": "hikaricp_connections_usage_seconds_count",
        "hikaricp_connections_usage_seconds_sum": "hikaricp_connections_usage_seconds_sum",
        "hikaricp_connections_usage_seconds_max": "hikaricp_connections_usage_seconds_max",
        "hikaricp_connections_timeout_total": "hikaricp_connections_timeout_total",
    }


# ---------------------------------------------------------------- 공통 유틸
def iso(ts):
    return datetime.fromtimestamp(ts, KST).isoformat(timespec="milliseconds")


def log(msg):
    line = f"[{iso(time.time())}] {msg}"
    print(line, flush=True)
    with open(EXP / "logs/harness.log", "a") as f:
        f.write(line + "\n")


def sh(cmd, check=False, **kw):
    r = subprocess.run(cmd, shell=isinstance(cmd, str), capture_output=True, text=True, **kw)
    if check and r.returncode != 0:
        raise RuntimeError(f"command failed: {cmd}\n{r.stdout}\n{r.stderr}")
    return r


def mysql(sql, user="root", pw="root", db="performance_lab"):
    r = sh(["docker", "exec", CONTAINER, "mysql", f"-u{user}", f"-p{pw}", "-N", "-B", db, "-e", sql])
    err = "\n".join(l for l in r.stderr.splitlines() if "Warning" not in l)
    if r.returncode != 0:
        raise RuntimeError(f"mysql error: {err}")
    return r.stdout


def prom(path, **params):
    with urllib.request.urlopen(f"{PROM}{path}?{urllib.parse.urlencode(params)}", timeout=60) as r:
        return json.load(r)


def prom_instant(q):
    res = prom("/api/v1/query", query=q)["data"]["result"]
    return res


def app_start_time():
    res = prom_instant("process_start_time_seconds")
    return res[0]["value"][1] if res else None


def mysql_status():
    q = "SHOW GLOBAL STATUS WHERE Variable_name IN (%s)" % ",".join(f"'{v}'" for v in MYSQL_VARS)
    t = time.time()
    r = sh(["docker", "exec", CONTAINER, "mysql", "-ulab", "-plab", "-N", "-B", "-e", q])
    vals = {}
    for line in r.stdout.splitlines():
        k, v = line.split("\t")
        vals[k] = int(v)
    if not vals:
        return {"ts": t, "time": iso(t), "error": r.stderr.strip()[-300:]}
    return {"ts": t, "time": iso(t), "values": vals}


def actual_config():
    """현재 실제 적용된 CPU/Memory/Pool/BufferPool 설정."""
    ins = json.loads(sh(["docker", "inspect", CONTAINER], check=True).stdout)[0]
    hc = ins["HostConfig"]
    bp = int(mysql("SELECT @@innodb_buffer_pool_size").strip())
    pool = prom_instant("hikaricp_connections_max")
    pmin = prom_instant("hikaricp_connections_min")
    idx = mysql("SELECT index_name, GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics "
                "WHERE table_schema='performance_lab' AND table_name='records' GROUP BY index_name").strip()
    return {
        "checked_at": iso(time.time()),
        "mysql_cpus": hc["NanoCpus"] / 1e9,
        "mysql_memory_bytes": hc["Memory"],
        "mysql_memory_swap_bytes": hc["MemorySwap"],
        "mysql_state": ins["State"]["Status"],
        "innodb_buffer_pool_size": bp,
        "hikari_max": float(pool[0]["value"][1]) if pool else None,
        "hikari_min": float(pmin[0]["value"][1]) if pmin else None,
        "indexes": idx.splitlines(),
    }


def table_sizes():
    mysql("ANALYZE TABLE performance_lab.records")
    out = mysql("SELECT table_rows, data_length, index_length, data_free FROM information_schema.tables "
                "WHERE table_schema='performance_lab' AND table_name='records'").split()
    cnt = int(mysql("SELECT COUNT(*) FROM performance_lab.records").strip())
    ts = mysql("SELECT file_size, allocated_size FROM information_schema.innodb_tablespaces "
               "WHERE name='performance_lab/records'").split()
    idx = mysql("SELECT index_name, stat_value*@@innodb_page_size FROM mysql.innodb_index_stats "
                "WHERE database_name='performance_lab' AND table_name='records' AND stat_name='size'")
    return {"count": cnt, "table_rows_estimate": int(out[0]), "data_length": int(out[1]),
            "index_length": int(out[2]), "data_free": int(out[3]),
            "tablespace_file_size": int(ts[0]) if ts else None,
            "index_sizes_bytes": {l.split("\t")[0]: int(l.split("\t")[1]) for l in idx.strip().splitlines()}}


# ---------------------------------------------------------------- 샘플러
class MysqlPoller(threading.Thread):
    def __init__(self):
        super().__init__(daemon=True)
        self.samples, self.stop_ev = [], threading.Event()

    def run(self):
        nxt = time.time()
        while not self.stop_ev.is_set():
            try:
                self.samples.append(mysql_status())
            except Exception as e:
                self.samples.append({"ts": time.time(), "error": repr(e)})
            nxt += MYSQL_POLL_S
            time.sleep(max(0, nxt - time.time()))

    def stop(self):
        self.stop_ev.set()


class DockerStats(threading.Thread):
    """컨테이너 재시작에도 다시 연결하는 Docker stats 스트림 수집기."""

    def __init__(self):
        super().__init__(daemon=True)
        self.samples, self.stop_ev, self.proc = [], threading.Event(), None

    def run(self):
        while not self.stop_ev.is_set():
            self.proc = subprocess.Popen(
                ["curl", "-sN", "--unix-socket", DOCKER_SOCK,
                 f"http://localhost/containers/{CONTAINER}/stats?stream=true"],
                stdout=subprocess.PIPE, text=True)
            for line in self.proc.stdout:
                if self.stop_ev.is_set():
                    break
                try:
                    s = json.loads(line)
                    self.samples.append(self.parse(s))
                except Exception:
                    continue
            time.sleep(1)

    @staticmethod
    def parse(s):
        cpu, pre = s["cpu_stats"], s["precpu_stats"]
        d_cpu = cpu["cpu_usage"]["total_usage"] - pre.get("cpu_usage", {}).get("total_usage", 0)
        d_sys = cpu.get("system_cpu_usage", 0) - pre.get("system_cpu_usage", 0)
        online = cpu.get("online_cpus", 1)
        mem = s.get("memory_stats", {})
        st = mem.get("stats", {})
        blk = {}
        for b in (s.get("blkio_stats", {}).get("io_service_bytes_recursive") or []):
            blk[b["op"].lower()] = blk.get(b["op"].lower(), 0) + b["value"]
        thr = cpu.get("throttling_data", {})
        return {
            "ts": time.time(), "read": s.get("read"),
            "cpu_percent": round(d_cpu / d_sys * online * 100, 3) if d_sys > 0 and pre.get("system_cpu_usage") else None,
            "cpu_total_usage_ns": cpu["cpu_usage"]["total_usage"], "online_cpus": online,
            "throttling_periods": thr.get("periods"), "throttled_periods": thr.get("throttled_periods"),
            "throttled_time_ns": thr.get("throttled_time"),
            "mem_usage_bytes": mem.get("usage"), "mem_inactive_file_bytes": st.get("inactive_file"),
            "mem_used_bytes": (mem.get("usage") or 0) - (st.get("inactive_file") or 0),
            "mem_anon_bytes": st.get("anon"), "mem_file_bytes": st.get("file"),
            "mem_limit_bytes": mem.get("limit"),
            "oom_events": st.get("oom") if "oom" in st else None,
            "blkio_read_bytes": blk.get("read"), "blkio_write_bytes": blk.get("write"),
        }

    def stop(self):
        self.stop_ev.set()
        if self.proc:
            self.proc.terminate()


# ---------------------------------------------------------------- 상태 파일
def set_status(exp, status, note=""):
    st = json.loads(STATUS_FILE.read_text()) if STATUS_FILE.exists() else {}
    e = st.get(exp, {})
    now = iso(time.time())
    if status == "RUNNING":
        e["started"] = now
    if status in ("COMPLETED", "FAILED", "SKIPPED"):
        e["finished"] = now
    e["status"], e["note"] = status, note
    st[exp] = e
    STATUS_FILE.write_text(json.dumps(st, ensure_ascii=False, indent=2))
    order = ["03-mysql-pk-baseline", "04-large-dataset", "05-connection-pool", "06-db-cpu",
             "07-db-memory", "08-buffer-pool", "09-disk-io", "10-index-explain"]
    lines = ["# 실험 실행 상태", "", f"갱신: {now}", "",
             "| 실험 | 상태 | 시작 | 종료 | 비고 |", "|---|---|---|---|---|"]
    for k in order:
        v = st.get(k, {"status": "PENDING"})
        lines.append(f"| {k} | {v.get('status')} | {v.get('started', '')} | {v.get('finished', '')} | {v.get('note', '')} |")
    (EXP / "execution-status.md").write_text("\n".join(lines) + "\n")


# ---------------------------------------------------------------- 실험 실행기
class Experiment:
    def __init__(self, name, uri):
        self.name, self.uri = name, uri
        self.dir = EXP / name
        for d in ["k6", "prometheus", "mysql", "docker", "sql"]:
            (self.dir / d).mkdir(parents=True, exist_ok=True)
        self.timeline = self.dir / "timeline.csv"
        if not self.timeline.exists():
            with open(self.timeline, "w", newline="") as f:
                csv.writer(f).writerow(["condition", "phase", "vus", "start", "end", "start_epoch_ms",
                                        "end_epoch_ms", "duration_s", "timezone", "k6_exit_code"])
        self.rows_file = self.dir / "summary-rows.json"
        self.rows = json.loads(self.rows_file.read_text()) if self.rows_file.exists() else []
        self.poller, self.dstats = MysqlPoller(), DockerStats()
        self.poller.start(); self.dstats.start()
        self.last_end = None
        time.sleep(2)

    def close(self):
        self.poller.stop(); self.dstats.stop()

    def rest(self):
        if self.last_end is not None:
            wait = REST - (time.time() - self.last_end)
            if wait > 0:
                time.sleep(wait)

    def _k6(self, script, vus, env, tag):
        export, logf = self.dir / f"k6/{tag}.json", self.dir / f"k6/{tag}.log"
        args = ["k6", "run", "--vus", str(vus), "--duration", f"{DURATION}s", "--summary-export", str(export)]
        for k, v in env.items():
            args += ["-e", f"{k}={v}"]
        args.append(str(script))
        with open(logf, "w") as f:
            s = time.time()
            rc = subprocess.run(args, stdout=f, stderr=subprocess.STDOUT).returncode
            e = time.time()
        self.last_end = e
        return s, e, rc

    def _timeline(self, cond, phase, vus, s, e, rc):
        with open(self.timeline, "a", newline="") as f:
            csv.writer(f).writerow([cond, phase, vus, iso(s), iso(e), int(s * 1000), int(e * 1000),
                                    round(e - s, 3), "Asia/Seoul (UTC+09:00)", rc])

    def run_condition(self, cond, script, env, vus_list, warmup=True, extra=None):
        """warm-up(VU 10, 결과 제외) 후 VU별 본 측정."""
        cfg = actual_config()
        (self.dir / f"sql/{cond}-config.json").write_text(json.dumps(cfg, ensure_ascii=False, indent=2))
        if warmup:
            self.rest()
            log(f"{self.name} {cond} warm-up VU {WARMUP_VU}")
            s, e, rc = self._k6(script, WARMUP_VU, env, f"{cond}-warmup-vu-{WARMUP_VU}")
            self._timeline(cond, "warmup", WARMUP_VU, s, e, rc)
        for v in vus_list:
            self.rest()
            log(f"{self.name} {cond} VU {v}")
            app_before = app_start_time()
            pre = mysql_status()
            s, e, rc = self._k6(script, v, env, f"{cond}-vu-{v}")
            post = mysql_status()
            self._timeline(cond, "test", v, s, e, rc)
            time.sleep(2.5)  # 마지막 scrape 반영
            row = self.collect(cond, v, s, e, rc, pre, post, cfg, app_before, extra or {})
            self.rows.append(row)
            self.rows_file.write_text(json.dumps(self.rows, ensure_ascii=False, indent=2))
            log(f"  -> rps={row['k6'].get('rps')} avg={row['k6'].get('avg')} fail={row['k6'].get('error_rate')}")

    # ------------------------------------------------------------ 수집/요약
    def collect(self, cond, v, s, e, rc, pre, post, cfg, app_before, extra):
        tag = f"{cond}-vu-{v}"
        qs, qe = math.floor(s), math.ceil(e)
        pdoc = {"condition": cond, "vus": v, "range": {"start": iso(qs), "end": iso(qe), "start_epoch": qs,
                                                     "end_epoch": qe, "step": "1s"},
                "metrics": {}, "unavailable": {}}
        for n, q in prom_metrics(self.uri).items():
            try:
                resp = prom("/api/v1/query_range", query=q, start=qs, end=qe, step="1s")
            except Exception as ex:
                resp = {"status": "error", "error": repr(ex)}
            entry = {"query": q, "response": resp}
            if resp.get("status") != "success" or not resp["data"]["result"]:
                entry["status"] = "수집 불가"
                pdoc["unavailable"][n] = "해당 구간에 시계열 없음" if resp.get("status") == "success" else resp.get("error")
            pdoc["metrics"][n] = entry
        (self.dir / f"prometheus/{tag}.json").write_text(json.dumps(pdoc, ensure_ascii=False, indent=2))

        msamples = [x for x in self.poller.samples if s - 1 <= x["ts"] <= e + 1]
        pv, qv = pre.get("values", {}), post.get("values", {})
        delta = {k: qv[k] - pv[k] for k in MYSQL_COUNTERS if k in pv and k in qv}
        mdoc = {"condition": cond, "vus": v, "window": {"start": iso(s), "end": iso(e)},
                "poll_interval_target_s": MYSQL_POLL_S, "source": "SHOW GLOBAL STATUS via docker exec",
                "pre_snapshot": pre, "post_snapshot": post, "counter_delta": delta,
                "note": "Max_used_connections는 서버 기동 이후 최고값", "samples": msamples}
        (self.dir / f"mysql/{tag}.json").write_text(json.dumps(mdoc, ensure_ascii=False, indent=2))

        dsamples = [x for x in self.dstats.samples if s - 1 <= x["ts"] <= e + 1]
        ddoc = {"condition": cond, "vus": v, "container": CONTAINER, "window": {"start": iso(s), "end": iso(e)},
                "source": "Docker Engine API stats stream (약 1초 간격)", "cpu_percent_note": "100% = 1코어",
                "samples": dsamples}
        (self.dir / f"docker/{tag}.json").write_text(json.dumps(ddoc, ensure_ascii=False, indent=2))

        row = {"condition": cond, "vus": v, "start": iso(s), "end": iso(e), "k6_exit": rc, **extra,
               "config": {k: cfg[k] for k in ("mysql_cpus", "mysql_memory_bytes", "innodb_buffer_pool_size",
                                              "hikari_max")},
               "k6": summarize_k6(self.dir / f"k6/{tag}.json"),
               "prom": summarize_prom(pdoc, s, e),
               "mysql": summarize_mysql(delta, msamples, post),
               "docker": summarize_docker(dsamples, cfg["mysql_cpus"]),
               "app_restarted": app_before != app_start_time()}
        if row["k6"].get("error_rate"):
            row["errors"] = collect_errors(self.dir / f"k6/{tag}.log", s, e)
        return row


def collect_errors(k6log, s, e):
    lines = [l for l in Path(k6log).read_text().splitlines() if "level=warn" in l or "level=error" in l][:20]
    app = []
    p = EXP / "logs/app.log"
    if p.exists():
        app = [l for l in p.read_text(errors="ignore").splitlines() if " ERROR " in l or "Exception" in l][-20:]
    return {"k6_log": lines, "app_log_tail": app}


def summarize_k6(path):
    try:
        m = json.loads(Path(path).read_text())["metrics"]
    except Exception as ex:
        return {"error": repr(ex)}
    d, w, it = m["http_req_duration"], m["http_req_waiting"], m["iteration_duration"]
    ck = m.get("checks", {})
    return {"total": m["http_reqs"]["count"], "rps": round(m["http_reqs"]["rate"], 2),
            "error_rate": m["http_req_failed"]["value"],
            "checks_pass": ck.get("passes"), "checks_fail": ck.get("fails"),
            "avg": round(d["avg"], 3), "p50": round(d["med"], 3), "p90": round(d["p(90)"], 3),
            "p95": round(d["p(95)"], 3), "p99": round(d["p(99)"], 3), "p999": round(d["p(99.9)"], 3),
            "min": round(d["min"], 3), "max": round(d["max"], 3),
            "waiting_avg": round(w["avg"], 3), "waiting_p95": round(w["p(95)"], 3),
            "iter_avg": round(it["avg"], 3), "iter_p99": round(it["p(99)"], 3), "iter_max": round(it["max"], 3)}


def _series(pdoc, name, filt=None):
    out = []
    for r in pdoc["metrics"][name]["response"].get("data", {}).get("result", []):
        if filt and not filt(r["metric"]):
            continue
        out.append([(float(t), float(x)) for t, x in r["values"]])
    return out


def _inner(series, s, e):
    """앞뒤 유휴 시점을 뺀 구간 내부 값."""
    vals = [x for t, x in series if math.ceil(s) + 1 <= t <= math.floor(e)]
    return vals or [x for _, x in series]


def summarize_prom(pdoc, s, e):
    res = {}

    def gauge(name, key, scale=1.0):
        ss = _series(pdoc, name)
        if not ss:
            res[key] = None
            return
        v = _inner(ss[0], s, e)
        res[key + "_avg"] = round(sum(v) / len(v) * scale, 3)
        res[key + "_max"] = round(max(v) * scale, 3)

    def delta(name):
        ss = _series(pdoc, name)
        if not ss:
            return None
        return sum(x[-1][1] - x[0][1] for x in ss)

    gauge("process_cpu_usage", "process_cpu")
    gauge("system_cpu_usage", "system_cpu")
    d = delta("process_cpu_time_ns_total")
    res["process_cpu_seconds"] = round(d / 1e9, 2) if d is not None else None
    heap = [list(x) for x in zip(*[[v for _, v in sr] for sr in _series(pdoc, "jvm_memory_used_bytes",
                                                                      lambda m: m.get("area") == "heap")])]
    res["heap_used_max_mib"] = round(max(sum(x) for x in heap) / 2**20, 1) if heap else None
    hc = [list(x) for x in zip(*[[v for _, v in sr] for sr in _series(pdoc, "jvm_memory_committed_bytes",
                                                                    lambda m: m.get("area") == "heap")])]
    res["heap_committed_max_mib"] = round(max(sum(x) for x in hc) / 2**20, 1) if hc else None
    gauge("jvm_threads_live_threads", "live_threads")
    gc_c, gc_s = delta("jvm_gc_pause_seconds_count"), delta("jvm_gc_pause_seconds_sum")
    res["gc_count"] = int(gc_c) if gc_c is not None else None
    res["gc_pause_ms"] = round(gc_s * 1000, 1) if gc_s is not None else None
    gauge("tomcat_threads_current_threads", "tomcat_current")
    gauge("tomcat_threads_busy_threads", "tomcat_busy")
    gauge("tomcat_threads_config_max_threads", "tomcat_max")
    gauge("tomcat_connections_current_connections", "tomcat_conn")
    hc_, hs_ = delta("http_server_requests_seconds_count"), delta("http_server_requests_seconds_sum")
    res["http_count"] = int(hc_) if hc_ is not None else None
    res["http_avg_ms"] = round(hs_ / hc_ * 1000, 4) if hc_ else None
    gauge("hikaricp_connections_active", "hikari_active")
    gauge("hikaricp_connections_idle", "hikari_idle")
    gauge("hikaricp_connections_pending", "hikari_pending")
    gauge("hikaricp_connections", "hikari_total")
    ac, asum = delta("hikaricp_connections_acquire_seconds_count"), delta("hikaricp_connections_acquire_seconds_sum")
    res["hikari_acquire_avg_ms"] = round(asum / ac * 1000, 4) if ac else None
    gauge("hikaricp_connections_acquire_seconds_max", "hikari_acquire_maxgauge", 1000)
    uc, usum = delta("hikaricp_connections_usage_seconds_count"), delta("hikaricp_connections_usage_seconds_sum")
    res["hikari_usage_avg_ms"] = round(usum / uc * 1000, 4) if uc else None
    gauge("hikaricp_connections_usage_seconds_max", "hikari_usage_maxgauge", 1000)
    to = delta("hikaricp_connections_timeout_total")
    res["hikari_timeouts"] = int(to) if to is not None else None
    res["unavailable"] = list(pdoc["unavailable"].keys())
    return res


def summarize_mysql(delta, samples, post):
    ok = [x["values"] for x in samples if "values" in x]
    req, rd = delta.get("Innodb_buffer_pool_read_requests"), delta.get("Innodb_buffer_pool_reads")
    res = {"delta": delta,
           "bp_hit_ratio": round(1 - rd / req, 6) if req else None,
           "threads_connected_max": max((x["Threads_connected"] for x in ok), default=None),
           "threads_running_avg": round(sum(x["Threads_running"] for x in ok) / len(ok), 2) if ok else None,
           "threads_running_max": max((x["Threads_running"] for x in ok), default=None),
           "max_used_connections": post.get("values", {}).get("Max_used_connections"),
           "pages_data_end": post.get("values", {}).get("Innodb_buffer_pool_pages_data"),
           "pages_free_end": post.get("values", {}).get("Innodb_buffer_pool_pages_free"),
           "samples": len(ok)}
    return res


def summarize_docker(samples, cpus):
    c = [x["cpu_percent"] for x in samples if x.get("cpu_percent") is not None]
    m = [x["mem_used_bytes"] for x in samples if x.get("mem_used_bytes")]

    def d(k):
        v = [x[k] for x in samples if x.get(k) is not None]
        return v[-1] - v[0] if len(v) > 1 else None
    res = {"cpu_pct_avg": round(sum(c) / len(c), 1) if c else None, "cpu_pct_max": round(max(c), 1) if c else None,
           "mem_used_max_mib": round(max(m) / 2**20, 1) if m else None,
           "blk_read_delta_mib": round(d("blkio_read_bytes") / 2**20, 2) if d("blkio_read_bytes") is not None else None,
           "blk_write_delta_mib": round(d("blkio_write_bytes") / 2**20, 2) if d("blkio_write_bytes") is not None else None,
           "throttled_periods_delta": d("throttled_periods"),
           "throttled_time_ms_delta": round(d("throttled_time_ns") / 1e6, 1) if d("throttled_time_ns") is not None else None,
           "samples": len(samples)}
    if c and cpus:
        res["cpu_pct_of_limit_avg"] = round(sum(c) / len(c) / cpus, 1)
    return res


# ---------------------------------------------------------------- summary.md
def fmt(x, nd=None):
    if x is None:
        return "-"
    if isinstance(x, float):
        if nd is not None:
            return f"{x:,.{nd}f}"
        return f"{x:,.3f}" if abs(x) < 1000 else f"{x:,.1f}"
    if isinstance(x, int):
        return f"{x:,}"
    return str(x)


def standard_tables(rows, cond_label="조건"):
    k = ["| {c} | VU | Total | RPS | Error | Avg | P50 | P90 | P95 | P99 | P99.9 | Max | Waiting Avg | Iter Avg |".format(c=cond_label),
         "|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|"]
    a = [f"| {cond_label} | VU | Proc CPU avg | Sys CPU avg | CPU s | Heap max MiB | GC n / ms | Tomcat busy avg/max | Tomcat cur max | Conn max | 서버 avg ms |",
         "|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|"]
    h = [f"| {cond_label} | VU | Active avg/max | Idle avg | Pending avg/max | Total max | Acquire avg ms | Acquire max ms | Usage avg ms | Timeouts |",
         "|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|"]
    m = [f"| {cond_label} | VU | ΔCom_select | ΔRows_read | ΔBP req | ΔBP reads | BP Hit | ΔData reads | Thr_running avg/max | Thr_conn max | ΔLock waits |",
         "|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|"]
    d = [f"| {cond_label} | VU | Docker CPU% avg/max | CPU% of limit avg | Mem MiB max | Blk read MiB | Blk write MiB | Throttled periods | Throttled ms |",
         "|---|---:|---:|---:|---:|---:|---:|---:|---:|"]
    for r in rows:
        c, v, K, P, M, D = r["condition"], r["vus"], r["k6"], r["prom"], r["mysql"], r["docker"]
        k.append(f"| {c} | {v} | {fmt(K.get('total'))} | {fmt(K.get('rps'), 1)} | {fmt((K.get('error_rate') or 0) * 100, 3)}% | "
                 f"{fmt(K.get('avg'))} | {fmt(K.get('p50'))} | {fmt(K.get('p90'))} | {fmt(K.get('p95'))} | {fmt(K.get('p99'))} | "
                 f"{fmt(K.get('p999'))} | {fmt(K.get('max'))} | {fmt(K.get('waiting_avg'))} | {fmt(K.get('iter_avg'))} |")
        a.append(f"| {c} | {v} | {fmt(P.get('process_cpu_avg'))} | {fmt(P.get('system_cpu_avg'))} | {fmt(P.get('process_cpu_seconds'))} | "
                 f"{fmt(P.get('heap_used_max_mib'))} | {fmt(P.get('gc_count'))} / {fmt(P.get('gc_pause_ms'))} | "
                 f"{fmt(P.get('tomcat_busy_avg'), 1)}/{fmt(P.get('tomcat_busy_max'), 0)} | {fmt(P.get('tomcat_current_max'), 0)} | "
                 f"{fmt(P.get('tomcat_conn_max'), 0)} | {fmt(P.get('http_avg_ms'), 4)} |")
        h.append(f"| {c} | {v} | {fmt(P.get('hikari_active_avg'), 1)}/{fmt(P.get('hikari_active_max'), 0)} | {fmt(P.get('hikari_idle_avg'), 1)} | "
                 f"{fmt(P.get('hikari_pending_avg'), 1)}/{fmt(P.get('hikari_pending_max'), 0)} | {fmt(P.get('hikari_total_max'), 0)} | "
                 f"{fmt(P.get('hikari_acquire_avg_ms'), 4)} | {fmt(P.get('hikari_acquire_maxgauge_max'), 3)} | {fmt(P.get('hikari_usage_avg_ms'), 4)} | "
                 f"{fmt(P.get('hikari_timeouts'))} |")
        dl = M["delta"]
        m.append(f"| {c} | {v} | {fmt(dl.get('Com_select'))} | {fmt(dl.get('Innodb_rows_read'))} | {fmt(dl.get('Innodb_buffer_pool_read_requests'))} | "
                 f"{fmt(dl.get('Innodb_buffer_pool_reads'))} | {fmt(M.get('bp_hit_ratio'), 6)} | {fmt(dl.get('Innodb_data_reads'))} | "
                 f"{fmt(M.get('threads_running_avg'), 1)}/{fmt(M.get('threads_running_max'))} | {fmt(M.get('threads_connected_max'))} | "
                 f"{fmt(dl.get('Innodb_row_lock_waits'))} |")
        d.append(f"| {c} | {v} | {fmt(D.get('cpu_pct_avg'), 1)}/{fmt(D.get('cpu_pct_max'), 1)} | {fmt(D.get('cpu_pct_of_limit_avg'), 1)} | "
                 f"{fmt(D.get('mem_used_max_mib'), 1)} | {fmt(D.get('blk_read_delta_mib'), 2)} | {fmt(D.get('blk_write_delta_mib'), 2)} | "
                 f"{fmt(D.get('throttled_periods_delta'))} | {fmt(D.get('throttled_time_ms_delta'), 1)} |")
    out = ["## k6 (ms)", "", *k, "", "## Spring Boot / JVM / Tomcat", "", *a, "", "## HikariCP", "", *h, "",
           "## MySQL (구간 Delta)", "", *m, "", "## Docker (lab-mysql)", "", *d, ""]
    unavailable = sorted({u for r in rows for u in r["prom"].get("unavailable", [])})
    restarted = [f"{r['condition']} VU {r['vus']}" for r in rows if r.get("app_restarted")]
    errs = [f"{r['condition']} VU {r['vus']}" for r in rows if r["k6"].get("error_rate")]
    sat = [f"{r['condition']} VU {r['vus']}(Pending max {fmt(r['prom'].get('hikari_pending_max'), 0)})" for r in rows if (r["prom"].get("hikari_pending_max") or 0) > 0]
    tos = [f"{r['condition']} VU {r['vus']}({r['prom'].get('hikari_timeouts')})" for r in rows if (r["prom"].get("hikari_timeouts") or 0) > 0]
    out += ["## 수집 상태", "",
            f"- Prometheus 수집 불가 지표: {', '.join(unavailable) if unavailable else '없음'}",
            f"- 측정 중 앱 재시작: {', '.join(restarted) if restarted else '없음'}",
            f"- HTTP 실패 발생 구간: {', '.join(errs) if errs else '없음'} (원인은 summary-rows.json의 errors 필드)",
            f"- Connection Pool 포화(Hikari Pending > 0) 관측: {', '.join(sat) if sat else '없음'} (pool 크기는 바꾸지 않고 기록만 했어요)",
            f"- Connection Timeout 발생: {', '.join(tos) if tos else '없음'}",
            "- Prometheus 게이지 avg/max는 구간 앞뒤 유휴 시점을 뺀 값, 카운터는 구간 전체 증가량이에요.",
            "- MySQL 누적 카운터는 각 k6 실행 직전·직후 스냅샷의 Delta예요. BP Hit = 1 - ΔBP reads / ΔBP req.",
            ""]
    return "\n".join(out)


def common_env_md(cfg):
    ins = json.loads(sh(["docker", "inspect", CONTAINER]).stdout)[0]
    lb = ins["Config"]["Labels"]
    ver = mysql("SELECT VERSION()").strip()
    return f"""## 공통 환경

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
| MySQL | {ver}, 컨테이너 `lab-mysql` (compose 프로젝트 `{lb.get('com.docker.compose.project')}`, 경로 `{lb.get('com.docker.compose.project.working_dir')}`, 볼륨 `db_study_mysql-data`). 이 레포의 compose가 아니라 db_study compose로 만든 기존 컨테이너를 그대로 썼어요 |
| MySQL 기준 자원 | CPU {cfg['mysql_cpus']}, Memory {cfg['mysql_memory_bytes'] / 2**30:.0f} GiB(swap 포함 동일 = swap 없음), Buffer Pool {cfg['innodb_buffer_pool_size'] / 2**20:.0f} MiB, `innodb_flush_method=O_DIRECT` |
| k6 | v2.4.0, Closed Model(sleep 없음), warm-up VU 10 30초(결과 제외), 측정 30초, 휴식 30초 |
| Prometheus | scrape 1s, `query_range` step 1s |
| MySQL 상태 수집 | `SHOW GLOBAL STATUS` 1초 목표 폴링 + 각 k6 실행 직전·직후 스냅샷 |
| Docker 수집 | Docker Engine API `/containers/lab-mysql/stats?stream=true` (약 1초) |
"""
