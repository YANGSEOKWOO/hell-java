"""실험 03. MySQL PK 단건 조회 Baseline."""
import json, sys, traceback
import lab

NAME = "03-mysql-pk-baseline"
RECORD_ID = "0SETS8318NWWK"
VUS = [1, 10, 50, 100, 200, 500]


def main():
    lab.set_status(NAME, "RUNNING")
    ex = lab.Experiment(NAME, "/records/{id}")
    try:
        cfg = lab.actual_config()
        sizes = lab.table_sizes()
        (ex.dir / "sql/table-size.json").write_text(json.dumps(sizes, indent=2))
        ex.run_condition("same-pk", lab.K6DIR / "02-mysql-pk-baseline.js", {"RECORD_ID": RECORD_ID}, VUS)
        ex.close()
        (ex.dir / "environment.md").write_text(f"""# 실험 03 환경 — MySQL PK 단건 조회 Baseline

- 대상: `GET /records/{{id}}`, 모든 요청이 같은 PK `{RECORD_ID}` (DB id {int(lab.mysql(f"SELECT id FROM records WHERE category='exp03'").strip())})
- 검증: HTTP 200, 응답 `id` 일치 (`k6/02-mysql-pk-baseline.js`)
- 데이터: records {sizes['count']}건 (시드 1건, `POST /records`로 생성, category `exp03`)
- 실험 시작 시 실제 설정: `sql/same-pk-config.json`

{lab.common_env_md(cfg)}""")
        rows = ex.rows
        (ex.dir / "summary.md").write_text("# 실험 03 결과 — MySQL PK 단건 조회 Baseline\n\n"
            "비교 기준(Ping, 실험 02)은 `../02-monitored-baseline/summary.md`예요. 해석은 하지 않아요.\n\n"
            + lab.standard_tables(rows))
        lab.set_status(NAME, "COMPLETED", f"{len(rows)}개 VU 측정")
    except Exception as e:
        ex.close()
        (ex.dir / "failure.log").write_text(traceback.format_exc())
        lab.set_status(NAME, "FAILED", repr(e)[:200])
        raise


if __name__ == "__main__":
    main()
