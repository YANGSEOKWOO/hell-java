"""records 테이블에 실험 데이터를 누적 적재 (multi-row batch INSERT).

- 식별: title이 'exp04-' 로 시작하는 행만 실험 데이터
- PK: 애플리케이션과 같은 TSID 형식 (2020-01-01 기준 ms << 22 | 22bit 랜덤+카운터)
- category 분포 (행 번호 i 기준, 실험 10 선택도 비교용):
    i % 10000 == 1  -> 'rare'      (약 0.01%)
    그 외 i 짝수     -> 'common'    (약 50%)
    그 외 홀수       -> 'c00'~'c48' (각 약 1%)
- content: 500자 (seed 고정 문자열 풀 1000개에서 선택)
사용: python3 load_data.py <목표 건수>
"""
import json, random, subprocess, sys, time
from datetime import datetime, timezone
import lab

TSID_EPOCH = 1577836800000
ALPHA = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
BATCH = 1000


def enc(n):
    return "".join(ALPHA[(n >> (5 * (12 - i))) & 31] for i in range(13))


def category(i):
    if i % 10000 == 1:
        return "rare"
    if i % 2 == 0:
        return "common"
    return f"c{(i // 2) % 49:02d}"


def current_count():
    return int(lab.mysql("SELECT COUNT(*) FROM records WHERE title LIKE 'exp04-%'").strip())


def load(target):
    have = current_count()
    if have >= target:
        return {"loaded": 0, "seconds": 0.0, "total": have}
    rng = random.Random(42)
    pool = ["".join(rng.choices("abcdefghijklmnopqrstuvwxyz ", k=500)) for _ in range(1000)]
    base_ms = int(time.time() * 1000)
    p = subprocess.Popen(["docker", "exec", "-i", lab.CONTAINER, "mysql", "-ulab", "-plab", "performance_lab"],
                         stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    t0 = time.time()
    i = have + 1
    while i <= target:
        n = min(BATCH, target - i + 1)
        blk = (i - have - 1) // BATCH
        ms = base_ms + blk
        r = random.Random(ms)
        start = r.randrange(0, (1 << 22) - BATCH)
        created = datetime.fromtimestamp(ms / 1000, timezone.utc).strftime("%Y-%m-%d %H:%M:%S.%f")
        vals = []
        for k in range(n):
            j = i + k
            tsid = ((ms - TSID_EPOCH) << 22) | (start + k)
            vals.append(f"({tsid},'exp04-{j}','{pool[j % 1000]}','{category(j)}','{created}')")
        p.stdin.write("INSERT INTO records (id,title,content,category,created_at) VALUES " + ",".join(vals) + ";\n")
        i += n
    p.stdin.close()
    err = p.stderr.read()
    rc = p.wait()
    sec = time.time() - t0
    if rc != 0:
        raise RuntimeError(f"load failed rc={rc}: {err[-500:]}")
    return {"loaded": target - have, "seconds": round(sec, 2), "total": current_count()}


def export_ids(path):
    out = lab.sh(["docker", "exec", lab.CONTAINER, "mysql", "-ulab", "-plab", "-N", "-B", "performance_lab",
                  "-e", "SELECT id FROM records WHERE title LIKE 'exp04-%' ORDER BY id"], check=True).stdout
    ids = [enc(int(x)) for x in out.split()]
    random.Random(42).shuffle(ids)
    with open(path, "w") as f:
        json.dump(ids, f)
    return len(ids)


if __name__ == "__main__":
    print(json.dumps(load(int(sys.argv[1]))))
