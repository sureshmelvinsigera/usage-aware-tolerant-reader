# ReadSet: artifact for "Usage-Aware Tolerant Reader: Field-Level Compatibility for Event-Driven Microservices"

Suresh Sigera, St. John's University. Repository: https://github.com/sureshmelvinsigera/usage-aware-tolerant-reader

Contents

| Folder | What it is |
|---|---|
| `benchmark/` | Four Spring Boot 3 consumer systems (orders, payments, inventory, telemetry), 15 `@KafkaListener` consumers, and `CATALOG.md`, the hard-case catalog fixed before the systems were written. Each system has a standard `pom.xml`. |
| `core/` | The ReadSet extractor (`Extractor`, ASM 9 abstract interpretation), the schema model built from Jackson introspection (`SchemaModel`), the gate rule (`Gate`), and the command-line entry point (`Main`). |
| `harness/` | `MutationHarness` (RQ1 ground truth by value mutation) and `AvroBench` (RQ2 projected decoding throughput). |
| `scripts/` | `rq1_metrics.py` (recall and precision with the paper's conflict rule) and `rq4_extraction.py` (extraction time, compile baseline, manifest size). |
| `out/` | All raw results used in the paper: manifests, ground truth (seed 42 plus seeds 1 to 5), RQ1 metrics, Avro runs, extraction timings. |
| `spring-stubs/` | Stand-ins for the four Spring annotations the benchmark uses. Only needed to compile offline; see the note below. |

## Note on Spring

The results were produced in an environment without access to Maven Central, so the benchmark
was compiled against `spring-stubs/` (same annotation names and retention as Spring's). The
extractor reads annotations from bytecode and the harness calls listener methods directly, so
neither depends on the Spring runtime. To build the systems with real Spring Boot, run
`mvn -q package` in any `benchmark/<system>` folder and point the extractor at `target/classes`.

## Reproduce (Java 21, Python 3)

Dependencies: ASM 9.7, Jackson 2.14, Avro 1.8.2 and their transitive jars (on Debian or Ubuntu:
`apt-get install libasm-java libjackson2-databind-java libavro-java`).

```bash
J=/usr/share/java
CP=$J/asm.jar:$J/asm-tree.jar:$J/asm-analysis.jar:$J/asm-util.jar:$J/jackson-databind.jar:$J/jackson-core.jar:$J/jackson-annotations.jar
AVRO=$J/avro.jar:$J/jackson-core-asl.jar:$J/jackson-mapper-asl.jar:$J/slf4j-api.jar:$J/slf4j-nop.jar:$J/commons-compress.jar:$J/paranamer.jar:$J/xz.jar:$J/snappy-java.jar

javac -d build/stubs $(find spring-stubs -name '*.java')
for s in orders payments inventory telemetry; do
  javac -d build/bench/$s -cp build/stubs:$CP $(find benchmark/$s -name '*.java'); done
javac -d build/core -cp $CP $(find core/src -name '*.java')
javac -d build/harness -cp build/core:$CP:$AVRO $(find harness/src -name '*.java')

for s in orders payments inventory telemetry; do
  java -cp build/core:build/stubs:$CP readset.Main build/bench/$s bench. out/manifests/$s
  java -cp build/harness:build/core:build/stubs:$CP readset.harness.MutationHarness build/bench/$s bench. out/groundtruth/$s.json 40 42
  java -cp build/harness:build/core:build/stubs:$CP:$AVRO readset.harness.AvroBench build/bench/$s bench. out/manifests/$s out/avro-$s.json 20000 15
done
python3 scripts/rq1_metrics.py
python3 scripts/rq4_extraction.py
```

License: Apache 2.0.
