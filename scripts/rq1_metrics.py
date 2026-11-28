"""RQ1: compare the gate's blocked set B(c) with mutation ground truth G(c).

B(c) = { p in P(S) : exists r in R(c) with conflict(p, r) }, where
conflict(p, r) <=> p is a segment-wise prefix of base(r), or r = q* and q is a prefix of p.
"""
import json
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
SYSTEMS = ["orders", "payments", "inventory", "telemetry"]


def segs(p):
    return [] if p == "" else p.split(".")


def prefix(p, r):
    a, b = segs(p), segs(r)
    return len(a) <= len(b) and b[: len(a)] == a


def parse(entry):
    """Manifest entry -> (base path, wholesale?)."""
    if entry == "*":
        return "", True
    if entry.endswith(".*"):
        return entry[:-2], True
    return entry, False


def conflict(p, r):
    base, whole = r
    return prefix(p, base) or (whole and prefix(base, p))


def main():
    rows, tot = [], {"G": 0, "B": 0, "GB": 0, "P": 0}
    misses = []
    for s in SYSTEMS:
        gt = json.loads((ROOT / "out/groundtruth" / f"{s}.json").read_text())
        for consumer, g in sorted(gt.items()):
            man = json.loads((ROOT / "out/manifests" / s / f"{consumer}.json").read_text())
            P = g["paths"]
            R = [parse(e) for e in man["reads"]]
            G = set(g["G"])
            B = {p for p in P if any(conflict(p, r) for r in R)}
            gb = G & B
            whole = sum(1 for _, w in R if w)
            rows.append({
                "system": s, "consumer": consumer, "P": len(P), "G": len(G), "B": len(B),
                "recall": len(gb) / len(G) if G else 1.0,
                "precision": len(gb) / len(B) if B else 1.0,
                "blanket_precision": len(G) / len(P),
                "wholesale_marks": whole, "entries": len(R),
                "unblocked_by_gate": len(P) - len(B),
            })
            misses += [(s, consumer, p) for p in sorted(G - B)]
            for k, v in (("G", len(G)), ("B", len(B)), ("GB", len(gb)), ("P", len(P))):
                tot[k] += v
    agg = {
        "consumers": len(rows),
        "paths_total": tot["P"],
        "G_total": tot["G"], "B_total": tot["B"],
        "micro_recall": tot["GB"] / tot["G"],
        "micro_precision": tot["GB"] / tot["B"],
        "blanket_micro_precision": tot["G"] / tot["P"],
        "paths_unblocked_share": 1 - tot["B"] / tot["P"],
        "misses": misses,
        "consumers_with_wholesale": sum(1 for r in rows if r["wholesale_marks"] > 0),
        "consumers_root_wholesale": sum(1 for r in rows if r["B"] == r["P"]),
    }
    out = {"rows": rows, "aggregate": agg}
    (ROOT / "out/rq1.json").write_text(json.dumps(out, indent=2))
    print(f"{'system':10}{'consumer':24}{'|P|':>5}{'|G|':>5}{'|B|':>5}{'recall':>8}{'prec':>7}{'blanket':>9}")
    for r in rows:
        print(f"{r['system']:10}{r['consumer']:24}{r['P']:>5}{r['G']:>5}{r['B']:>5}"
              f"{r['recall']:>8.2f}{r['precision']:>7.2f}{r['blanket_precision']:>9.2f}")
    print(json.dumps(agg, indent=2))
    return 0 if not misses else 1


if __name__ == "__main__":
    sys.exit(main())
