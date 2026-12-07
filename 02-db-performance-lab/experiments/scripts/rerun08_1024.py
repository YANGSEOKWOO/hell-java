"""실험 08 재실행 (첫 시도 ERROR 1238 수정 후). pool은 실험 05 후보로 고정, 끝나면 최초 설정 복원."""
import json, time, traceback
import lab, run_rest as rr

sel = json.loads((lab.EXP / "05-connection-pool/pool-selection.json").read_text())
rr.BASE_POOL = sel["candidate"]
rr.ensure_common_env(); rr.restore_baseline()
name = "08-buffer-pool"
lab.set_status(name, "RUNNING", f"재실행 (pool {rr.BASE_POOL})")
t = time.time()
try:
    st, note = rr.exp08((1024,))
    lab.set_status(name, st, note + " (1024MiB 3차 시도, 첫 시도 ERROR 1238 실패는 attempt1-failed/)")
except Exception as e:
    (lab.EXP / name / "failure.log").write_text(traceback.format_exc())
    lab.set_status(name, "FAILED", "재실행 실패: " + repr(e)[:200])
times = json.loads((lab.EXP / "logs/durations.json").read_text())
times["08-buffer-pool (1024MiB 3차)"] = round(time.time() - t)
(lab.EXP / "logs/durations.json").write_text(json.dumps(times, indent=2))
rr.BASE_POOL = 10
final = rr.restore_baseline(); rr.restore_indexes()
time.sleep(5)
final["hikari_after"] = lab.actual_config()
(lab.EXP / "logs/final-restore.json").write_text(json.dumps(final, indent=2, ensure_ascii=False))
lab.log(f"08 재실행 후 최초 설정 복원: {final}")
