#!/usr/bin/env bash
# Measures playback on a connected device with an APK of the perf build type.
# Usage: perf-run.sh APK OUT_DIR [WPM] [WORDS] [TRIALS] [STALL_MS]
# STALL_MS blocks the main thread once per trial, two seconds after playback starts.
# Set KEEP_SETTINGS=1 to use the adaptive default delays in place of uniform timing.
set -euo pipefail

if [ $# -lt 2 ]; then
  sed -n '2,5s/^# //p' "$0" >&2
  exit 2
fi

APK="$1"
OUT_DIR="$2"
WPM="${3:-500}"
WORDS="${4:-100}"
TRIALS="${5:-1}"
STALL_MS="${6:-0}"

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PACKAGE="org.tomasino.stutter.perf"
RECEIVER="${PACKAGE}/org.tomasino.stutter.perf.PerfReceiver"
ACTIVITY="${PACKAGE}/org.tomasino.stutter.ReaderActivity"
DEVICE_CSV="/sdcard/Android/data/${PACKAGE}/files/playback.csv"
UNIFORM=true
if [ "${KEEP_SETTINGS:-0}" = 1 ]; then UNIFORM=false; fi

command_app() {
  local action="$1"
  shift
  adb shell am broadcast -n "$RECEIVER" -a "org.tomasino.stutter.perf.${action}" "$@" >/dev/null
}

# Narrow and wide words, some twice in a row. No punctuation, so that only the speed sets the time.
fixture() {
  awk -v count="$1" 'BEGIN {
    size = split("ill the the window moment said said little mammoth it was with reading tilt wow and", words, " ")
    for (i = 0; i < count; i++) printf "%s%s", (i ? " " : ""), words[i % size + 1]
  }'
}

tap_play() {
  local bounds
  adb shell uiautomator dump /sdcard/stutter-window.xml >/dev/null
  bounds="$(adb shell cat /sdcard/stutter-window.xml | tr '>' '\n' \
    | sed -n 's/.*content-desc="Play".*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/p' | head -1)"
  if [ -z "$bounds" ]; then
    echo "ERROR: no Play button on the screen. Unlock the device and set its language to English." >&2
    exit 1
  fi
  # shellcheck disable=SC2086 # Four numbers.
  set -- $bounds
  adb shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2))
}

mkdir -p "$OUT_DIR"
adb install -r "$APK" >/dev/null
{
  echo "apk_sha256=$(sha256sum "$APK" | cut -d' ' -f1)"
  echo "device=$(adb shell getprop ro.product.model | tr -d '\r')"
  echo "build=$(adb shell getprop ro.build.fingerprint | tr -d '\r')"
  echo "peak_refresh_rate=$(adb shell settings get system peak_refresh_rate | tr -d '\r')"
  echo "brightness=$(adb shell settings get system screen_brightness | tr -d '\r')"
  echo "font_scale=$(adb shell settings get system font_scale | tr -d '\r')"
  echo "wpm=${WPM} words=${WORDS} trials=${TRIALS} stall_ms=${STALL_MS} uniform=${UNIFORM}"
} | tee "${OUT_DIR}/device.txt"

command_app CONFIGURE --ei wpm "$WPM" --ez uniform "$UNIFORM"
sleep 2
# Uniform timing, with room for the pauses of adaptive timing.
SECONDS_NEEDED=$((WORDS * 60 / WPM + 6))
if [ "$UNIFORM" = false ]; then SECONDS_NEEDED=$((SECONDS_NEEDED * 2)); fi

for trial in $(seq 1 "$TRIALS"); do
  name="${WPM}wpm-${trial}"
  adb shell am start -S -W -n "$ACTIVITY" --es extra_text "'$(fixture "$WORDS")'" >/dev/null
  sleep 3
  command_app RESET
  device_trace="/data/misc/perfetto-traces/stutter-${name}.pftrace"
  adb shell perfetto --background --txt -c - -o "$device_trace" >/dev/null <<CONFIG
buffers { size_kb: 131072 fill_policy: RING_BUFFER }
data_sources { config { name: "android.surfaceflinger.frametimeline" } }
data_sources { config { name: "linux.process_stats" } }
data_sources { config { name: "linux.ftrace" ftrace_config {
  ftrace_events: "sched/sched_switch"
  atrace_categories: "gfx" atrace_categories: "view" atrace_categories: "dalvik"
  atrace_apps: "${PACKAGE}"
} } }
duration_ms: $(((SECONDS_NEEDED + 4) * 1000))
CONFIG
  sleep 1
  tap_play
  if [ "$STALL_MS" -gt 0 ]; then
    sleep 2
    command_app STALL --ei ms "$STALL_MS"
  fi
  sleep 1
  adb shell dumpsys display | grep -m1 -i 'mActiveRenderFrameRate\|mActiveSfDisplayMode\|refreshRate' \
    > "${OUT_DIR}/${name}-display.txt" || true
  sleep "$((SECONDS_NEEDED + 4))"
  command_app DUMP
  sleep 1
  adb pull "$DEVICE_CSV" "${OUT_DIR}/${name}.csv" >/dev/null
  adb pull "$device_trace" "${OUT_DIR}/${name}.pftrace" >/dev/null
  uv run --no-project "${ROOT_DIR}/scripts/perf_report.py" "${OUT_DIR}/${name}.csv" \
    --words "$WORDS" --wpm "$WPM" --trace "${OUT_DIR}/${name}.pftrace" | tee "${OUT_DIR}/${name}.txt"
done
