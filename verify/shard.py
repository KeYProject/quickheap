#!/usr/bin/env python3
"""Split verify/contracts.list into balanced shards for parallel CI jobs.

  python3 verify/shard.py <index> <count> [OUT.list]
      Write shard <index> (0-based) of <count> to OUT.list (default: stdout). Rows are assigned
      greedily, longest first, to the shard with the least total runtime so far (LPT scheduling),
      using the per-row seconds in verify/row-times.tsv; rows without a recorded time count as
      DEFAULT_SECS. Comment lines of contracts.list are copied into every shard. The assignment
      depends only on contracts.list and row-times.tsv, so every job computes the same partition.

  python3 verify/shard.py --plan <count>
      Print the planned total seconds and row count of every shard.

  python3 verify/shard.py --update-times
      Rewrite verify/row-times.tsv from the last gate summary (verify/proofs/.verify-summary.tsv).
"""
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
LIST = os.path.join(ROOT, "verify", "contracts.list")
TIMES = os.path.join(ROOT, "verify", "row-times.tsv")
SUMMARY = os.path.join(ROOT, "verify", "proofs", ".verify-summary.tsv")
DEFAULT_SECS = 120


def read_times():
    times = {}
    if os.path.exists(TIMES):
        for line in open(TIMES):
            if line.startswith("#") or not line.strip():
                continue
            name, secs = line.rstrip("\n").split("\t")[:2]
            times[name] = int(secs)
    return times


def read_rows():
    comments, rows = [], []
    for line in open(LIST):
        if line.startswith("#") or not line.strip():
            comments.append(line)
        else:
            rows.append(line)
    return comments, rows


def plan(count):
    times = read_times()
    _, rows = read_rows()
    keyed = []
    for i, line in enumerate(rows):
        name = line.split("\t")[1]
        keyed.append((times.get(name, DEFAULT_SECS), i, line))
    keyed.sort(key=lambda t: (-t[0], t[1]))
    shards = [[0, []] for _ in range(count)]
    for secs, i, line in keyed:
        target = min(range(count), key=lambda s: (shards[s][0], s))
        shards[target][0] += secs
        shards[target][1].append((i, line))
    # keep list order inside a shard
    return [(total, [line for _, line in sorted(items)]) for total, items in shards]


def main(argv):
    if len(argv) == 2 and argv[1] == "--update-times":
        header = [l for l in open(TIMES) if l.startswith("#")] if os.path.exists(TIMES) else []
        with open(TIMES, "w") as out:
            out.writelines(header)
            for line in open(SUMMARY):
                f = line.rstrip("\n").split("\t")
                if len(f) >= 3 and f[2].isdigit():
                    out.write(f"{f[0]}\t{f[2]}\n")
        return 0
    if len(argv) == 3 and argv[1] == "--plan":
        for i, (total, lines) in enumerate(plan(int(argv[2]))):
            print(f"shard {i}: {len(lines)} rows, {total} s planned")
        return 0
    if len(argv) in (3, 4):
        index, count = int(argv[1]), int(argv[2])
        if not 0 <= index < count:
            sys.exit("index out of range")
        comments, _ = read_rows()
        lines = plan(count)[index][1]
        out = open(argv[3], "w") if len(argv) == 4 else sys.stdout
        out.writelines(comments + lines)
        return 0
    sys.exit(__doc__)


if __name__ == "__main__":
    sys.exit(main(sys.argv))
