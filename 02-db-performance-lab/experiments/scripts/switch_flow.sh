#!/bin/zsh
# 실험 04 완료를 기다렸다가 기존 run_rest.py를 멈추고 run_flow.py로 전환
EXP=/Users/swyang/Desktop/Project/hell-java/02-db-performance-lab/experiments
until python3 -c "import json,sys; s=json.load(open('$EXP/execution-status.json')); sys.exit(0 if s['04-large-dataset']['status'] in ('COMPLETED','FAILED') else 1)"; do sleep 2; done
echo "04 done $(date '+%T')"
pkill -f "run_rest.py 4"; sleep 1
pkill -f "containers/lab-mysql/stats"
if [ -d $EXP/05-connection-pool ]; then mv $EXP/05-connection-pool $EXP/logs/05-aborted-$(date +%H%M%S); echo "moved partial 05"; fi
echo "[$(date '+%FT%T')] run_rest.py 중지, run_flow.py로 전환 (사용자 요청: 05 → pool 판단 → 04 재측정 → 06)" >> $EXP/logs/harness.log
cd $EXP/scripts && python3 run_flow.py > $EXP/logs/run_flow.out 2>&1
echo "flow exit=$?"
