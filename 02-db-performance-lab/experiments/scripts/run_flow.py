"""조정된 흐름: 05 → 적절한 Pool 크기 후보 선정 → (필요 시) 04 일부 재측정 → 06~10.

Pool 후보 선정 규칙(측정값 기반 기계적 규칙, 최종 판단은 사용자):
  실패율 또는 Connection Timeout이 있는 pool은 제외. 남은 pool 중 VU 100과 VU 500 모두에서 RPS가 해당 VU 최고 RPS의 95% 이상인 pool 중 가장 작은 값.
  같은 조건이 없으면 VU 500 RPS가 가장 높은 pool.
재측정: 후보가 기준값 10과 다를 때만, 1,000,000건 same/random 패턴을 후보 pool로 VU 10·100·500 측정
  (04-large-dataset에 `n1000000-{mode}-pool{P}` 이름으로 추가, 기존 결과는 그대로 둠).
06~10은 실험 05 후보 pool로 고정(사용자 지시 2026-12-07). 종료 후 pool 10 등 최초 설정으로 복원.
"""
import json, time, traceback
import lab
import run_rest as rr

THRESHOLD = 0.95


def choose_pool():
    rows = json.loads((lab.EXP / "05-connection-pool/summary-rows.json").read_text())
    by = {}
    for r in rows:
        by.setdefault(r["pool"], {})[r["vus"]] = r

    def bad(p):
        return [f"VU {v}: error {by[p][v]['k6'].get('error_rate')}, timeout {by[p][v]['prom'].get('hikari_timeouts')}"
                for v in by[p] if (by[p][v]["k6"].get("error_rate") or 0) > 0 or (by[p][v]["prom"].get("hikari_timeouts") or 0) > 0]

    eligible = [p for p in by if not bad(p)]
    best = {v: max((by[p][v]["k6"]["rps"] for p in eligible if v in by[p]), default=None) for v in (100, 500)}
    table, cand = [], None
    for p in sorted(by):
        excl = bad(p)
        ok = (not excl) and all(v in by[p] and best[v] and by[p][v]["k6"]["rps"] >= best[v] * THRESHOLD for v in (100, 500))
        for v in sorted(by[p]):
            r = by[p][v]; K, P, D = r["k6"], r["prom"], r["docker"]
            table.append({"pool": p, "vus": v, "rps": K.get("rps"), "ratio_to_best": round(K["rps"] / best[v], 4) if best.get(v) else None,
                          "error_rate": K.get("error_rate"), "p95": K.get("p95"), "p99": K.get("p99"),
                          "pending_avg": P.get("hikari_pending_avg"), "pending_max": P.get("hikari_pending_max"),
                          "acquire_avg_ms": P.get("hikari_acquire_avg_ms"), "usage_avg_ms": P.get("hikari_usage_avg_ms"),
                          "timeouts": P.get("hikari_timeouts"), "mysql_cpu_pct_avg": D.get("cpu_pct_avg"),
                          "spring_cpu_avg": P.get("process_cpu_avg"), "system_cpu_avg": P.get("system_cpu_avg"),
                          "excluded": "; ".join(excl), "meets_rule": ok})
        if ok and cand is None:
            cand = p
    fallback = False
    if cand is None:
        fallback = True
        pool_ok = eligible or list(by)
        cand = max(pool_ok, key=lambda p: by[p].get(500, {}).get("k6", {}).get("rps", 0))
    res = {"rule": f"실패율·Connection Timeout이 없는 pool 중 VU 100·500 모두 최고 RPS의 {THRESHOLD:.0%} 이상인 가장 작은 pool",
           "best_rps_among_eligible": best, "candidate": cand, "fallback_used": fallback,
           "excluded_pools": {p: bad(p) for p in by if bad(p)}, "table": table}
    (lab.EXP / "05-connection-pool/pool-selection.json").write_text(json.dumps(res, indent=2, ensure_ascii=False))
    lines = ["", "## 적절한 Pool 크기 후보 (기계적 규칙)", "",
             f"- 규칙: {res['rule']}",
             f"- 후보: **{cand}**{' (규칙 충족 pool이 없어 VU 500 RPS 최고 pool로 대체)' if fallback else ''}",
             f"- 제외된 pool: {', '.join(f'{p}({v})' for p, v in res['excluded_pools'].items()) or '없음'}",
             "- 확정 판단이 아니라 측정값에 규칙을 적용한 결과예요. 실험 06~10은 이 후보 pool로 고정했어요.", "",
             "| Pool | VU | RPS | 최고 대비 | Error % | P95 | P99 | Pending avg/max | Acquire avg ms | Usage avg ms | Timeouts | MySQL CPU% | Spring CPU | System CPU | 규칙 충족 |",
             "|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|"]
    for t in table:
        lines.append(f"| {t['pool']} | {t['vus']} | {lab.fmt(t['rps'], 1)} | {lab.fmt(t['ratio_to_best'], 3)} | "
                     f"{lab.fmt((t['error_rate'] or 0) * 100, 3)} | {lab.fmt(t['p95'])} | {lab.fmt(t['p99'])} | "
                     f"{lab.fmt(t['pending_avg'], 1)}/{lab.fmt(t['pending_max'], 0)} | {lab.fmt(t['acquire_avg_ms'], 4)} | "
                     f"{lab.fmt(t['usage_avg_ms'], 4)} | {lab.fmt(t['timeouts'])} | {lab.fmt(t['mysql_cpu_pct_avg'], 1)} | "
                     f"{lab.fmt(t['spring_cpu_avg'])} | {lab.fmt(t['system_cpu_avg'])} | {'예' if t['meets_rule'] else '아니오'} |")
    lines.append("\n`최고 대비`는 VU 100·500에서만 규칙에 쓰여요. VU 10 값은 참고용이에요.")
    with open(lab.EXP / "05-connection-pool/summary.md", "a") as f:
        f.write("\n".join(lines) + "\n")
    return res


def compare04(rows, pool):
    base = {(r["mode"], r["vus"]): r for r in rows if r["condition"] in ("n1000000-same", "n1000000-random")}
    new = {(r["mode"], r["vus"]): r for r in rows if r.get("pool") == pool and r["condition"].endswith(f"-pool{pool}")}
    out = [f"## Pool 10 vs Pool {pool} 비교 (1,000,000건)", "",
           "| 패턴 | VU | Pool | RPS | Avg | P95 | P99 | Error % | Pending avg/max | Acquire avg ms | Usage avg ms | MySQL CPU% | Spring CPU | BP Hit |",
           "|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|"]
    for mode in ["same", "random"]:
        for v in rr.VUS:
            for label, src in [(10, base), (pool, new)]:
                r = src.get((mode, v))
                if not r:
                    continue
                K, P, D, M = r["k6"], r["prom"], r["docker"], r["mysql"]
                out.append(f"| {mode} | {v} | {label} | {lab.fmt(K.get('rps'), 1)} | {lab.fmt(K.get('avg'))} | {lab.fmt(K.get('p95'))} | "
                           f"{lab.fmt(K.get('p99'))} | {lab.fmt((K.get('error_rate') or 0) * 100, 3)} | "
                           f"{lab.fmt(P.get('hikari_pending_avg'), 1)}/{lab.fmt(P.get('hikari_pending_max'), 0)} | "
                           f"{lab.fmt(P.get('hikari_acquire_avg_ms'), 4)} | {lab.fmt(P.get('hikari_usage_avg_ms'), 4)} | "
                           f"{lab.fmt(D.get('cpu_pct_avg'), 1)} | {lab.fmt(P.get('process_cpu_avg'))} | {lab.fmt(M.get('bp_hit_ratio'), 6)} |")
    out.append("\nPool 10 행은 실험 04 본 측정, 후보 pool 행은 실험 05 이후 재측정이에요. 측정 시각이 달라요(`timeline.csv`).")
    return "\n".join(out) + "\n"


def remeasure04(pool):
    name = "04-large-dataset"
    rr.app("stop")
    if not rr.app("start", pool):
        raise rr.CommonEnvError(f"pool {pool} 기동 실패")
    time.sleep(3)
    cfg = lab.actual_config()
    if cfg["hikari_max"] != pool:
        raise RuntimeError(f"pool 적용 실패 {cfg}")
    ex = lab.Experiment(name, rr.URI)
    try:
        ex.last_end = time.time()
        n = 1000000
        for mode in ["same", "random"]:
            ex.run_condition(f"n{n}-{mode}-pool{pool}", rr.K6_RANDOM, {"ID_FILE": rr.ids_file(n), "MODE": mode},
                             rr.VUS, extra={"rows": n, "mode": mode, "pool": pool})
        ex.close()
        body = (ex.dir / "summary.md").read_text()
        add = [r for r in ex.rows if r.get("pool") == pool]
        body += (f"\n# 추가 측정 — Pool {pool} 재측정 (실험 05 후보)\n\n"
                 f"1,000,000건 same/random을 pool {pool}(minimum-idle 동일)로 다시 측정했어요. 조건 이름 `n1000000-{{mode}}-pool{pool}`.\n"
                 "기존 pool 10 결과는 위 표에 그대로 있어요.\n\n" + compare04(ex.rows, pool) + "\n" + lab.standard_tables(add))
        (ex.dir / "summary.md").write_text(body)
    finally:
        ex.close()
        rr.app("stop"); rr.app("start", 10)


def main():
    rr.ensure_common_env()
    rr.restore_baseline()
    name = "05-connection-pool"
    lab.set_status(name, "RUNNING")
    t = time.time()
    times = json.loads((lab.EXP / "logs/durations.json").read_text()) if (lab.EXP / "logs/durations.json").exists() else {}
    try:
        st, note = rr.exp05()
        sel = choose_pool()
        lab.log(f"pool 후보: {sel['candidate']}")
        lab.set_status(name, st, f"{note}, pool 후보 {sel['candidate']}")
    except Exception as e:
        (lab.EXP / name / "failure.log").write_text(traceback.format_exc())
        lab.set_status(name, "FAILED", repr(e)[:200])
        sel = None
    times[name] = round(time.time() - t)
    rr.restore_baseline()
    (lab.EXP / "logs/durations.json").write_text(json.dumps(times, indent=2))

    if sel and sel["candidate"] != 10:
        t = time.time()
        try:
            remeasure04(sel["candidate"])
            st = json.loads(lab.STATUS_FILE.read_text())["04-large-dataset"]
            lab.set_status("04-large-dataset", "COMPLETED", st.get("note", "") + f" + pool {sel['candidate']} 재측정")
        except Exception as e:
            (lab.EXP / "04-large-dataset/remeasure-failure.log").write_text(traceback.format_exc())
            lab.log(f"04 재측정 실패 {e}")
        times["04-large-dataset (pool 재측정)"] = round(time.time() - t)
        (lab.EXP / "logs/durations.json").write_text(json.dumps(times, indent=2))
        rr.restore_baseline()
    else:
        lab.log("pool 후보가 10이거나 선정 실패: 04 재측정 생략")

    # 실험 06~10: 실험 05 후보 pool로 고정 (포화가 생겨도 바꾸지 않고 기록만)
    if sel:
        rr.BASE_POOL = sel["candidate"]
    lab.log(f"실험 06~10 기준 pool = {rr.BASE_POOL} (maximum-pool-size = minimum-idle)")
    rr.restore_baseline()
    rr.main(6)

    # 최초 설정 복원: pool 10, CPU 2, Mem 2GiB, BP 128MiB, 인덱스(run_rest.exp10에서 복원)
    rr.BASE_POOL = 10
    final = rr.restore_baseline()
    rr.restore_indexes()
    (lab.EXP / "logs/final-restore.json").write_text(json.dumps(final, indent=2, ensure_ascii=False))
    lab.log(f"최초 설정 복원: {final}")


if __name__ == "__main__":
    main()
