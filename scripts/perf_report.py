#!/usr/bin/env python3
"""Reports playback timing from the CSV that scripts/perf-run.sh pulls from a device."""

import argparse
import csv
import io
import os
import shutil
import subprocess
import sys
from collections import defaultdict

MS = 1_000_000
CHAPTER_HOLD_NS = 1_000 * MS

# Joins each draw marker to the frame it was drawn in, and that frame to when it was presented.
# The trace has another clock than the CSV, so only the distance between the two is used.
PRESENT_SQL = """
WITH draws AS (
  SELECT s.name AS name, s.ts AS ts, tt.upid AS upid,
    -- A late frame moves to a newer vsync, which a second, inner slice names.
    (SELECT CAST(REPLACE(REPLACE(a.name, 'Choreographer#doFrame - resynced to ', ''),
       'Choreographer#doFrame ', '') AS INT)
     FROM ancestor_slice(s.id) a
     WHERE a.name GLOB 'Choreographer#doFrame*' ORDER BY a.depth DESC LIMIT 1) AS vsync
  FROM slice s JOIN thread_track t ON s.track_id = t.id JOIN thread tt USING (utid)
  WHERE s.name GLOB 'stutter.draw *'
)
SELECT d.name AS name, MIN(f.ts + f.dur) - d.ts AS offset
FROM draws d JOIN actual_frame_timeline_slice f
  ON f.upid = d.upid AND f.surface_frame_token = d.vsync
WHERE f.dur > 0 AND f.present_type NOT IN ('Dropped Frame', 'Unknown Present')
GROUP BY d.name, d.ts ORDER BY d.ts;
"""


def read(path):
    """The rows and the comment lines of a dump."""
    with open(path, encoding="utf-8") as file:
        lines = file.read().splitlines()
    notes = [line[1:] for line in lines if line.startswith("#")]
    rows = []
    for row in csv.DictReader(line for line in lines if not line.startswith("#")):
        rows.append({key: value if key == "kind" else int(value) if value else None for key, value in row.items()})
    return rows, notes


def presented(trace):
    """Time from draw to presentation by (generation, chapter, token), or why it is unknown."""
    tool = os.environ.get("TRACE_PROCESSOR") or shutil.which("trace_processor_shell") or shutil.which("trace_processor")
    if not trace or not tool:
        return None, "no trace" if not trace else "trace_processor not found, set TRACE_PROCESSOR"
    query = trace + ".sql"
    with open(query, "w", encoding="utf-8") as file:
        file.write(PRESENT_SQL)
    result = subprocess.run([tool, "-q", query, trace], capture_output=True, text=True, check=False)
    os.remove(query)
    if result.returncode != 0:
        return None, "trace_processor failed: " + result.stderr.strip()[-300:]
    offsets = {}
    for row in csv.DictReader(io.StringIO(result.stdout)):
        key = tuple(int(part) for part in row["name"].split()[1:])
        offsets.setdefault(key, int(row["offset"]))
    return (offsets, None) if offsets else (None, "the trace holds no presented words")


def percentile(values, share):
    """Nearest rank."""
    ordered = sorted(values)
    return ordered[max(0, -(-len(ordered) * share // 100) - 1)]


def runs(rows):
    """Words between two starts of playback. Every run has its own timeline."""
    grouped = defaultdict(list)
    for row in rows:
        grouped[row["generation"], row["chapter"]].append(row)
    return grouped


def errors(rows, shown):
    """Onset errors against the deadlines as scheduled, and against those before any rebase."""
    scheduled, original = [], []
    shift = 0
    first = None
    for row in rows:
        if row["kind"] == "Rebase":
            shift += row["dispatch"]
        if row["kind"] != "Word" or shown(row) is None:
            continue
        if first is None:
            first = (shown(row), row["deadline"], shift)
        elapsed = shown(row) - first[0]
        planned = row["deadline"] - first[1]
        scheduled.append(abs(elapsed - planned))
        original.append(abs(elapsed - (planned - (shift - first[2]))))
    return scheduled, original


def describe(values, period):
    if not values:
        return "no words"
    parts = []
    for share in (50, 95, 99):
        value = percentile(values, share)
        intervals = f" ({value / period:.2f} refresh)" if period else ""
        parts.append(f"p{share} {value / MS:.2f} ms{intervals}")
    return ", ".join(parts)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv")
    parser.add_argument("--words", type=int, help="words in the fixture, to find lost ones at the end")
    parser.add_argument("--wpm", type=int, help="target speed, for uniform timing only")
    parser.add_argument("--trace", help="Perfetto trace of the same run")
    args = parser.parse_args()

    rows, notes = read(args.csv)
    for note in notes:
        print(note)
    offsets, problem = presented(args.trace)
    print("onset measured at: " + ("presentation" if offsets else f"draw. Presentation unavailable: {problem}"))

    def shown(row):
        if row["draw"] is None or offsets is None:
            return row["draw"]
        offset = offsets.get((row["generation"], row["chapter"], row["token"]))
        return None if offset is None else row["draw"] + offset

    periods = [row["dispatch"] for row in rows if row["kind"] == "Refresh"]
    print("refresh: " + (", ".join(f"{1e9 / period:.1f} Hz" for period in periods) or "unavailable"))
    if len(periods) > 1:
        print("WARNING: the refresh rate changed. Do not compare this trial as one mode.")
    period = periods[0] if len(periods) == 1 else None

    for (generation, chapter), run in runs(rows).items():
        words = [row for row in run if row["kind"] == "Word"]
        if not words:
            continue
        tokens = [row["token"] for row in words]
        drawn = [row for row in words if shown(row) is not None]
        last = args.words - 1 if args.words else max(tokens)
        missing = sorted(set(range(min(tokens), last + 1)) - {row["token"] for row in drawn})
        print(f"\nrun {generation}, chapter {chapter}: {len(words)} dispatched, {len(drawn)} shown")
        print(f"  missing: {len(missing)} {missing[:20]}")
        print(f"  duplicate advances: {len(tokens) - len(set(tokens))}")
        print(f"  out of order: {sum(b < a for a, b in zip(tokens, tokens[1:]))}")
        scheduled, original = errors(run, shown)
        print("  onset error, as scheduled: " + describe(scheduled, period))
        print("  onset error, before rebases: " + describe(original, period))
        if len(drawn) > 1:
            span = shown(drawn[-1]) - shown(drawn[0])
            planned = drawn[-1]["deadline"] - drawn[0]["deadline"]
            print(f"  pace: {planned / span:.2%} of the schedule")
            if args.wpm:
                actual = (drawn[-1]["token"] - drawn[0]["token"]) * 60e9 / span
                print(f"  effective speed: {actual:.1f} WPM, {actual / args.wpm - 1:+.2%} from target")
        rebases = [row["dispatch"] for row in run if row["kind"] == "Rebase"]
        print(f"  rebases: {len(rebases)}, {sum(rebases) / MS:.1f} ms in total")
        stalls = [row["dispatch"] - row["deadline"] for row in run if row["kind"] == "Stall"]
        print(f"  injected stalls: {len(stalls)}, {sum(stalls) / MS:.1f} ms in total")
        print(f"  pauses: {sum(row['kind'] == 'Pause' for row in run)}")

    # The hold after the last word is deliberate, so it is left out of the latency.
    words = [row for row in rows if row["kind"] == "Word" and shown(row) is not None]
    for before, after in zip(words, words[1:]):
        if after["chapter"] == before["chapter"] + 1:
            latency = shown(after) - shown(before) - CHAPTER_HOLD_NS
            print(f"chapter {before['chapter']} to {after['chapter']}: {latency / MS:.1f} ms after the hold")
    return 0


if __name__ == "__main__":
    sys.exit(main())
