#!/usr/bin/env bash
# What happens to an existing survival world when Abyssal Depths is added?
#
#   phase A  a plain Fabric server (no mods) makes a normal 1.21.11 world and
#            leaves a gold block in it at y -50 (an "old base")
#   phase B  the same world with the mod: old chunks must keep their blocks and
#            get a deep foundation down to -512; new chunks generate deep
#   phase C  started once more: old chunks must not be changed a second time
#
# Uses the real built jar on a real server, so it also proves the mixins work
# outside the development environment. Writes server-test.txt.
set -u
MC=1.21.11
LOADER=0.18.2
FAPI=0.140.0+1.21.11
ROOT=$(pwd)
JAR=$(ls "$ROOT"/build/libs/*.jar | grep -v -- '-sources' | head -1)
WORK="$ROOT/servertest"
OUT="$ROOT/server-test.txt"
rm -rf "$WORK" && mkdir -p "$WORK/mods" && cd "$WORK"

INSTALLER=$(curl -s https://meta.fabricmc.net/v2/versions/installer | python3 -c 'import json,sys; print(json.load(sys.stdin)[0]["version"])')
curl -sSfL -o fabric-server-launch.jar "https://meta.fabricmc.net/v2/versions/loader/$MC/$LOADER/$INSTALLER/server/jar" || { echo "could not download the Fabric server" > "$OUT"; exit 0; }
curl -sSfL -o fabric-api.jar "https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/$FAPI/fabric-api-$FAPI.jar" || { echo "could not download Fabric API" > "$OUT"; exit 0; }
echo "eula=true" > eula.txt
printf 'online-mode=false\nlevel-seed=abyss\nspawn-protection=0\nview-distance=6\nsimulation-distance=4\nsync-chunk-writes=false\nmax-tick-time=-1\n' > server.properties

# run_phase NAME COMMANDS...   ("sleep N" lines wait, everything else is typed into the console)
run_phase() {
  local name=$1; shift
  rm -f console logs/latest.log
  mkfifo console
  java -Xmx4G -jar fabric-server-launch.jar nogui < console > "phase-$name.out" 2>&1 &
  local pid=$!
  exec 3>console
  local started=no
  for i in $(seq 1 300); do
    sleep 2
    if grep -q "Done (" logs/latest.log 2>/dev/null; then started=yes; break; fi
    if ! kill -0 $pid 2>/dev/null; then break; fi
  done
  echo "phase $name started: $started" >> "$OUT"
  if [ "$started" = yes ]; then
    for line in "$@"; do
      case "$line" in
        sleep\ *) sleep "${line#sleep }" ;;
        *) echo "$line" >&3 ;;
      esac
    done
  fi
  echo "stop" >&3
  for i in $(seq 1 180); do kill -0 $pid 2>/dev/null || break; sleep 1; done
  kill -9 $pid 2>/dev/null
  exec 3>&-
  cp logs/latest.log "$ROOT/server-phase-$name.log" 2>/dev/null || cp "phase-$name.out" "$ROOT/server-phase-$name.log"
}

: > "$OUT"
echo "== phase A: vanilla world (no mods)" >> "$OUT"
run_phase A \
  "forceload add ~-40 ~-40 ~40 ~40" \
  "sleep 25" \
  "setblock ~3 -50 ~3 minecraft:gold_block" \
  "save-all flush" \
  "sleep 8"
grep -h "Preparing spawn\|Done (" "$ROOT/server-phase-A.log" | tail -2 >> "$OUT"

echo "== phase B: same world with Abyssal Depths" >> "$OUT"
cp "$JAR" mods/abyssal-depths.jar
cp fabric-api.jar mods/
run_phase B \
  "sleep 5" \
  "say CHECK old gold block at y -50 is still there:" \
  "execute if block ~3 -50 ~3 minecraft:gold_block" \
  "say CHECK old area has rock at y -300:" \
  "execute if block ~ -300 ~ minecraft:deepslate" \
  "say CHECK old area has bedrock at the new bottom -512:" \
  "execute if block ~ -512 ~ minecraft:bedrock" \
  "say CHECK old bedrock floor at -64 was turned into rock (expect failed):" \
  "execute if block ~ -64 ~ minecraft:bedrock" \
  "say CHECK old area has no void between -64 and -512 (expect failed):" \
  "execute if block ~ -200 ~ minecraft:air" \
  "forceload add ~-216 ~-40 ~-136 ~40" \
  "sleep 90" \
  "say CHECK new area has bedrock at -512:" \
  "execute if block ~-176 -512 ~ minecraft:bedrock" \
  "save-all flush" \
  "sleep 10"

echo "== phase C: restart, nothing may be filled twice" >> "$OUT"
run_phase C \
  "sleep 10" \
  "say CHECK still deepslate at -300 after restart:" \
  "execute if block ~ -300 ~ minecraft:deepslate" \
  "save-all flush" \
  "sleep 5"

for p in A B C; do
  f="$ROOT/server-phase-$p.log"
  echo "-- phase $p summary" >> "$OUT"
  grep -h "CHECK\|Test passed\|Test failed\|deep foundation\|Abyssal Depths" "$f" | sed 's/^\[[^]]*\] //' >> "$OUT"
  echo "errors: $(grep -c 'ERROR\|Exception' "$f")   heightmap warnings: $(grep -c 'Ignoring heightmap' "$f")   mixin problems: $(grep -ci 'mixin.*\(fail\|error\)' "$f")" >> "$OUT"
  grep -h -m 15 -A3 'ERROR\|Exception' "$f" | cut -c1-300 >> "$OUT"
done
echo "region files: old+new $(ls world/region | wc -l)" >> "$OUT"
cat "$OUT"
exit 0
