"""experiments/overall-summary.md 생성."""
import json
from pathlib import Path
import lab

EXP = lab.EXP


def load_rows(name):
    p = EXP / name / "summary-rows.json"
    return json.loads(p.read_text()) if p.exists() else []


def main():
    st = json.loads((EXP / "execution-status.json").read_text())
    dur = json.loads((EXP / "logs/durations.json").read_text()) if (EXP / "logs/durations.json").exists() else {}
    out = ["# 전체 실험 요약", "", "관측값만 모았어요. 병목 판단은 하지 않아요.", "",
           "## 실험 상태", "", "| 실험 | 상태 | 시작 | 종료 | 비고 |", "|---|---|---|---|---|"]
    for k, v in st.items():
        out.append(f"| {k} | {v.get('status')} | {v.get('started', '')} | {v.get('finished', '')} | {v.get('note', '')} |")

    # 기준: 실험 02 Ping
    ping = {}
    for v in [10, 100, 500]:
        p = EXP / f"02-monitored-baseline/k6/vu-{v}.json"
        if p.exists():
            m = json.loads(p.read_text())["metrics"]
            ping[v] = (m["http_reqs"]["rate"], m["http_req_duration"]["avg"], m["http_req_duration"]["p(99)"])

    out += ["", "## HTTP 부하 실험 주요 지표 (VU 10 / 100 / 500)", "",
            "| 실험 | 조건 | VU | RPS | Avg ms | P99 ms | Error % | Hikari Pending max | Acquire avg ms | MySQL CPU% avg | BP Hit | ΔBP reads | Thr_running max |",
            "|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|"]
    for v, (rps, avg, p99) in ping.items():
        out.append(f"| 02 Ping (기준) | ping | {v} | {rps:,.1f} | {avg:.3f} | {p99:.3f} | 0 | - | - | - | - | - | - |")
    for name in ["03-mysql-pk-baseline", "04-large-dataset", "05-connection-pool", "06-db-cpu", "07-db-memory",
                 "08-buffer-pool"]:
        for r in load_rows(name):
            if r["vus"] not in (10, 100, 500):
                continue
            K, P, M, D = r["k6"], r["prom"], r["mysql"], r["docker"]
            out.append(f"| {name[:2]} | {r['condition']} | {r['vus']} | {lab.fmt(K.get('rps'), 1)} | {lab.fmt(K.get('avg'))} | "
                       f"{lab.fmt(K.get('p99'))} | {lab.fmt((K.get('error_rate') or 0) * 100, 3)} | "
                       f"{lab.fmt(P.get('hikari_pending_max'), 0)} | {lab.fmt(P.get('hikari_acquire_avg_ms'), 4)} | "
                       f"{lab.fmt(D.get('cpu_pct_avg'), 1)} | {lab.fmt(M.get('bp_hit_ratio'), 6)} | "
                       f"{lab.fmt(M['delta'].get('Innodb_buffer_pool_reads'))} | {lab.fmt(M.get('threads_running_max'))} |")

    r10 = load_rows("10-index-explain")
    if r10:
        out += ["", "## 실험 10 (SQL 전용) 요약", "",
                "| 인덱스 | SELECT | category | 반환 행 | type | key | ANALYZE 전체 ms | LIMIT100 QPS |",
                "|---|---|---|---:|---|---|---:|---:|"]
        for r in r10:
            out.append(f"| {r['index_state']} | `{r['select']}` | {r['category']} | {r['returned_rows']:,} | {r['explain_type']} | "
                       f"{r['explain_key']} | {r['analyze_ms_full']} | {r['bench_limit100']['qps']:,} |")

    out += ["", "## 소요 시간 (초)", "", "| 실험 | 초 |", "|---|---:|"]
    for k, v in dur.items():
        out.append(f"| {k} | {v:,} |")
    out += ["", "각 실험의 전체 표는 `{실험}/summary.md`, 원본은 `k6/ prometheus/ mysql/ docker/ sql/`에 있어요.", ""]
    (EXP / "overall-summary.md").write_text("\n".join(out))


if __name__ == "__main__":
    main()
