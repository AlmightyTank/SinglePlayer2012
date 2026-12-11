#!/bin/sh
set -eu
REPO=$(CDPATH= cd -- "$(dirname -- "$0")/../.." && pwd)
TEMP_BASE=${TMPDIR:-/tmp}
TEMP_BASE=${TEMP_BASE%/}
FIXTURE=$(mktemp -d "$TEMP_BASE/sp2012-launcher.XXXXXX")
cleanup() {
    case "$FIXTURE" in "$TEMP_BASE"/sp2012-launcher.*) rm -rf -- "$FIXTURE" ;; *) exit 1 ;; esac
}
trap cleanup EXIT HUP INT TERM
ROOT="$FIXTURE/game with spaces"
mkdir -p "$ROOT/darkan-world-server/build/libs" "$ROOT/darkan-client/build/libs" \
    "$ROOT/darkan-cache" "$ROOT/jdk/bin" "$ROOT/world" "$ROOT/runtime/bin" "$ROOT/cache"
cp "$REPO/run.sh" "$ROOT/run.sh"
touch "$ROOT/darkan-world-server/build/libs/world-server-2.0.12-all.jar" \
    "$ROOT/darkan-client/build/libs/darkan-client-shaded-1.0.1-all.jar" \
    "$ROOT/darkan-cache/main_file_cache.dat2" "$ROOT/cache/main_file_cache.dat2"
cat > "$ROOT/jdk/bin/java" <<'JAVA'
#!/bin/sh
printf '%s\n' "$0" "$@" > "$CAPTURE"
JAVA
chmod +x "$ROOT/jdk/bin/java"
cp "$ROOT/jdk/bin/java" "$ROOT/runtime/bin/java"
export CAPTURE="$FIXTURE/arguments.txt"
export JAVA_HOME="$ROOT/jdk"

sh "$ROOT/run.sh" 25
grep -F "$ROOT/darkan-world-server/build/libs/world-server-2.0.12-all.jar:$ROOT/darkan-client/build/libs/darkan-client-shaded-1.0.1-all.jar" "$CAPTURE" >/dev/null
grep -Fx -- '-Ddarkan.xpRate=25' "$CAPTURE" >/dev/null
grep -Fx "$ROOT/jdk/bin/java" "$CAPTURE" >/dev/null

touch "$ROOT/world/world-server.jar"
sh "$ROOT/run.sh"
grep -F "$ROOT/darkan-world-server/build/libs/world-server-2.0.12-all.jar" "$CAPTURE" >/dev/null
if grep -F -- '-Ddarkan.xpRate=' "$CAPTURE" >/dev/null; then exit 1; fi

mkdir -p "$ROOT/darkan-world-server/.jdk24/bin"
cp "$ROOT/jdk/bin/java" "$ROOT/darkan-world-server/.jdk24/bin/java"
sh "$ROOT/run.sh"
grep -Fx "$ROOT/darkan-world-server/.jdk24/bin/java" "$CAPTURE" >/dev/null

touch "$ROOT/client.jar"
sh "$ROOT/run.sh" 50
grep -Fx "$ROOT/runtime/bin/java" "$CAPTURE" >/dev/null
grep -Fx -- "$ROOT/world/world-server.jar:$ROOT/client.jar" "$CAPTURE" >/dev/null

for rate in 0 000 invalid -1; do
    status=0
    sh "$ROOT/run.sh" "$rate" > "$FIXTURE/error.txt" 2>&1 || status=$?
    test "$status" -eq 2
done
rm "$ROOT/cache/main_file_cache.dat2"
status=0
sh "$ROOT/run.sh" > "$FIXTURE/error.txt" 2>&1 || status=$?
test "$status" -eq 1
grep -F 'cache is missing' "$FIXTURE/error.txt" >/dev/null
touch "$ROOT/cache/main_file_cache.dat2"
rm "$ROOT/runtime/bin/java"
status=0
sh "$ROOT/run.sh" > "$FIXTURE/error.txt" 2>&1 || status=$?
test "$status" -eq 1
grep -F 'Java runtime is missing' "$FIXTURE/error.txt" >/dev/null
printf '%s\n' 'PASS: Unix source/release layouts, paths with spaces, Java selection, XP rates and missing runtime/cache errors'
