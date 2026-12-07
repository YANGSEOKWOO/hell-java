#!/usr/bin/env python3
"""02-monitored-baseline 실험 실행기 (k6 + Prometheus HTTP API 수집)."""
import csv, json, math, subprocess, sys, time, urllib.parse, urllib.request
from datetime import datetime, timezone, timedelta
from pathlib import Path

ROOT = Path("/Users/swyang/Desktop/Project/hell-java/02-db-performance-lab")
SCRIPT = ROOT / "k6/01-baseline-ping.js"
OUT = ROOT / "experiments/02-monitored-baseline"
PROM = "http://localhost:9090"
KST = timezone(timedelta(hours=9), "KST")
VUS = [1, 10, 50, 100, 200, 500]
DURATION, REST = 30, 30

METRICS = {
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
    "http_server_requests_seconds_count": 'http_server_requests_seconds_count{uri="/records/ping"}',
    "http_server_requests_seconds_sum": 'http_server_requests_seconds_sum{uri="/records/ping"}',
}


def prom(path, **params):
    url = f"{PROM}{path}?{urllib.parse.urlencode(params)}"
    with urllib.request.urlopen(url, timeout=30) as r:
        return json.load(r)


def app_start():
    res = prom("/api/v1/query", query="process_start_time_seconds")["data"]["result"]
    return res[0]["value"][1] if res else None


def iso(ts):
    return datetime.fromtimestamp(ts, KST).isoformat(timespec="milliseconds")


def run_k6(vus, export, log):
    start = time.time()
    with open(log, "w") as f:
        rc = subprocess.run(
            ["k6", "run", "--vus", str(vus), "--duration", f"{DURATION}s",
             "--summary-export", str(export), str(SCRIPT)],
            stdout=f, stderr=subprocess.STDOUT).returncode
    end = time.time()
    return start, end, rc


def main():
    (OUT / "k6").mkdir(parents=True, exist_ok=True)
    (OUT / "prometheus").mkdir(parents=True, exist_ok=True)
    start_before = app_start()
    rows = []

    print("warm-up VU 10", flush=True)
    s, e, rc = run_k6(10, OUT / "k6/warmup-vu-10.json", OUT / "k6/warmup-vu-10.log")
    rows.append(("warmup", 10, s, e, rc))
    time.sleep(REST)

    for i, v in enumerate(VUS):
        print(f"VU {v}", flush=True)
        s, e, rc = run_k6(v, OUT / f"k6/vu-{v}.json", OUT / f"k6/vu-{v}.log")
        rows.append(("test", v, s, e, rc))
        if i < len(VUS) - 1:
            time.sleep(REST)

    start_after = app_start()
    time.sleep(3)  # 마지막 scrape 반영 대기

    with open(OUT / "timeline.csv", "w", newline="") as f:
        w = csv.writer(f)
        w.writerow(["phase", "vus", "start", "end", "start_epoch_ms", "end_epoch_ms",
                    "duration_s", "timezone", "k6_exit_code"])
        for phase, v, s, e, rc in rows:
            w.writerow([phase, v, iso(s), iso(e), int(s * 1000), int(e * 1000),
                        round(e - s, 3), "Asia/Seoul (UTC+09:00)", rc])

    for phase, v, s, e, rc in rows:
        if phase != "test":
            continue
        qs, qe = math.floor(s), math.ceil(e)
        doc = {"vus": v, "range": {"start": iso(qs), "end": iso(qe),
                                   "start_epoch": qs, "end_epoch": qe, "step": "1s"},
               "metrics": {}, "unavailable": []}
        for name, q in METRICS.items():
            resp = prom("/api/v1/query_range", query=q, start=qs, end=qe, step="1s")
            entry = {"query": q, "response": resp}
            if resp.get("status") != "success" or not resp["data"]["result"]:
                entry["status"] = "수집 불가 (해당 구간에 시계열 없음)"
                doc["unavailable"].append(name)
            doc["metrics"][name] = entry
        (OUT / f"prometheus/vu-{v}.json").write_text(json.dumps(doc, ensure_ascii=False, indent=2))

    meta = {"app_start_before": start_before, "app_start_after": start_after,
            "restarted_during_run": start_before != start_after}
    (OUT / "k6/run-meta.json").write_text(json.dumps(meta, indent=2))
    print("done", json.dumps(meta), flush=True)


if __name__ == "__main__":
    sys.exit(main())
