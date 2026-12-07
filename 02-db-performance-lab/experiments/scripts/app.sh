#!/bin/zsh
# Spring Boot 앱 CLI 실행/종료. 사용: app.sh start [POOL] | stop
ROOT=/Users/swyang/Desktop/Project/hell-java/02-db-performance-lab
JAVA=/opt/homebrew/Cellar/openjdk@25/25.0.5.1/libexec/openjdk.jdk/Contents/Home/bin/java
JAR=$ROOT/application/build/libs/performance-lab-0.0.1-SNAPSHOT.jar
LOG=$ROOT/experiments/logs/app.log
case "$1" in
  stop)
    PID=$(lsof -nP -tiTCP:8080 -sTCP:LISTEN)
    [ -z "$PID" ] && { echo "not running"; exit 0; }
    kill -TERM $PID
    for i in {1..30}; do kill -0 $PID 2>/dev/null || { echo "stopped $PID"; exit 0; }; sleep 1; done
    echo "still running $PID"; exit 1 ;;
  start)
    POOL=${2:-10}
    echo "=== start $(date '+%F %T %z') pool=$POOL" >> $LOG
    nohup $JAVA -XX:TieredStopAtLevel=1 -Dfile.encoding=UTF-8 -jar $JAR \
      --spring.datasource.hikari.maximum-pool-size=$POOL \
      --spring.datasource.hikari.minimum-idle=$POOL >> $LOG 2>&1 &
    for i in {1..60}; do
      s=$(curl -s localhost:8080/actuator/health | grep -o '"status":"[A-Z]*"' | head -1)
      [ "$s" = '"status":"UP"' ] && { echo "UP pid=$(lsof -nP -tiTCP:8080 -sTCP:LISTEN)"; exit 0; }
      sleep 1
    done
    echo "health not UP"; exit 1 ;;
esac
