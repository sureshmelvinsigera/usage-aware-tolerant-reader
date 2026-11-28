"""RQ4: extraction time (in process and command line), compile-time baseline, manifest size."""
import json, os, pathlib, statistics, subprocess, time, tempfile
ROOT = pathlib.Path(__file__).resolve().parent.parent
J = "/usr/share/java"
CP = ":".join(f"{J}/{j}" for j in ["asm.jar","asm-tree.jar","asm-analysis.jar","asm-util.jar",
     "jackson-databind.jar","jackson-core.jar","jackson-annotations.jar"])
RUN_CP = f"{ROOT}/build/core:{ROOT}/build/stubs:{CP}"
SYSTEMS = ["orders", "payments", "inventory", "telemetry"]

def wall(cmd, n=5):
    ts = []
    for _ in range(n):
        t0 = time.perf_counter(); subprocess.run(cmd, check=True, capture_output=True); ts.append(time.perf_counter() - t0)
    return statistics.median(ts)

rows = []
for s in SYSTEMS:
    srcs = [str(p) for p in (ROOT / "benchmark" / s).rglob("*.java")]
    loc = sum(1 for f in srcs for line in open(f) if line.strip())
    tmp = tempfile.mkdtemp()
    javac = wall(["javac", "-d", tmp, "-cp", f"{ROOT}/build/stubs:{CP}"] + srcs)
    cli = wall(["java", "-cp", RUN_CP, "readset.Main", f"{ROOT}/build/bench/{s}", "bench.", tmp + "/m"])
    out = subprocess.run(["java", "-cp", RUN_CP, "readset.Main", f"{ROOT}/build/bench/{s}", "bench.", tmp + "/t", "15"],
                         capture_output=True, text=True, check=True).stdout
    inproc = float(out.split("median=")[1].split()[0])
    sizes, entries, methods = [], [], []
    for f in sorted((ROOT / "out/manifests" / s).glob("*.json")):
        m = json.loads(f.read_text())
        core = {"consumer": m["consumer"], "version": "1.0.0", "subject": m["subject"], "schemaVersion": 1,
                "reads": m["reads"], "source": m["source"]}
        sizes.append(len(json.dumps(core, separators=(",", ":")).encode()))
        entries.append(len(m["reads"])); methods.append(m["methodsAnalyzed"])
    rows.append({"system": s, "sourceLines": loc, "consumers": len(sizes), "javacWallS": javac,
                 "extractCliWallS": cli, "extractInProcessMs": inproc,
                 "manifestBytes": sizes, "manifestEntries": entries, "methodsAnalyzed": methods})
    print(f"{s:10} loc={loc:4} javac={javac:.2f}s extractCLI={cli:.2f}s inproc={inproc:.1f}ms "
          f"bytes={min(sizes)}-{max(sizes)} entries={min(entries)}-{max(entries)} methods={methods}")
(ROOT / "out/rq4_extraction.json").write_text(json.dumps(rows, indent=2))
