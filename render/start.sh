#!/bin/sh
# Runs Kafka and the app side by side. If either one dies, exit so that the host
# restarts the whole container instead of leaving half of it running.

/etc/kafka/docker/run &
kafka=$!

/opt/java/openjdk/bin/java \
    -Xmx160m -Xss512k -XX:MaxMetaspaceSize=128m \
    -XX:+UseSerialGC -XX:TieredStopAtLevel=1 \
    -jar /app/app.jar &
app=$!

# Stop the app first, while Kafka is still up, so it can flush and commit offsets
stop() {
    kill "$app" 2>/dev/null
    wait "$app"
    kill "$kafka" 2>/dev/null
    wait "$kafka"
    exit 0
}
trap stop TERM INT

while kill -0 "$kafka" 2>/dev/null && kill -0 "$app" 2>/dev/null; do
    sleep 5 &
    wait $!
done

echo "Kafka or the app stopped, shutting down the container" >&2
kill "$app" "$kafka" 2>/dev/null
exit 1
