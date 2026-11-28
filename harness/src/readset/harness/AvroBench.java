package readset.harness;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayOutputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.*;
import org.apache.avro.Schema;
import org.apache.avro.generic.*;
import org.apache.avro.io.*;
import readset.Extractor;
import readset.Gate;
import readset.SchemaModel;
import readset.SchemaModel.Node;

/**
 * RQ4: Avro decode throughput with the full reader schema versus the projected reader schema
 * generated from each consumer's manifest. Records are named by path so that the same Java class
 * at two paths can be projected differently.
 *
 * Usage: AvroBench <classesDir> <appPrefix> <manifestDir> <outFile> <records> <reps>
 */
public final class AvroBench {
  public static void main(String[] args) throws Exception {
    Path classes = Paths.get(args[0]); String prefix = args[1]; Path manDir = Paths.get(args[2]);
    Path outFile = Paths.get(args[3]); int n = Integer.parseInt(args[4]); int reps = Integer.parseInt(args[5]);
    ObjectMapper json = new ObjectMapper();
    ArrayNode rows = json.createArrayNode();
    Extractor ex = new Extractor(classes);
    Map<String, List<Extractor.Listener>> byPayload = new TreeMap<>();
    for (Extractor.Listener l : ex.listeners()) byPayload.computeIfAbsent(l.payloadInternalName(), k -> new ArrayList<>()).add(l);

    try (URLClassLoader cl = new URLClassLoader(new URL[]{classes.toUri().toURL()}, AvroBench.class.getClassLoader())) {
      for (var entry : byPayload.entrySet()) {
        Class<?> payload = Class.forName(entry.getKey().replace('/', '.'), true, cl);
        SchemaModel schema = new SchemaModel(payload, new ObjectMapper(), prefix);
        Schema writer = avro(schema.root, null);
        MutationHarness.Generator gen = new MutationHarness.Generator(new Random(7), schema);
        List<byte[]> data = new ArrayList<>();
        GenericDatumWriter<Object> w = new GenericDatumWriter<>(writer);
        long bytes = 0;
        for (JsonNode e : gen.corpus(n)) {
          ByteArrayOutputStream bos = new ByteArrayOutputStream();
          BinaryEncoder enc = EncoderFactory.get().binaryEncoder(bos, null);
          w.write(toAvro(e, writer), enc); enc.flush();
          data.add(bos.toByteArray()); bytes += bos.size();
        }
        for (Extractor.Listener l : entry.getValue()) {
          JsonNode man = json.readTree(manDir.resolve(l.consumer() + ".json").toFile());
          List<String> reads = new ArrayList<>(); man.get("reads").forEach(r -> reads.add(r.asText()));
          Set<String> b = Gate.blocked(schema, reads);
          Schema reader = avro(schema.root, b);
          double[] m = interleaved(writer, reader, data, reps);
          double full = m[0], proj = m[1];
          ObjectNode row = rows.addObject();
          row.put("payload", payload.getSimpleName()).put("consumer", l.consumer())
             .put("pathsTotal", schema.paths().size()).put("pathsProjected", b.size())
             .put("records", n).put("avgRecordBytes", (double) bytes / n)
             .put("fullRecordsPerSec", full).put("projectedRecordsPerSec", proj).put("speedup", m[2]);
          System.out.printf(Locale.ROOT, "%-16s %-24s proj=%2d/%2d full=%,.0f/s proj=%,.0f/s x%.2f%n",
              payload.getSimpleName(), l.consumer(), b.size(), schema.paths().size(), full, proj, m[2]);
        }
      }
    }
    new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(outFile.toFile(), rows);
  }

  /**
   * Alternates full and projected decoding passes (order swapped every round) after warm-up of both,
   * and returns {median full rate, median projected rate, median per-round ratio}.
   */
  static double[] interleaved(Schema writer, Schema reader, List<byte[]> data, int reps) throws Exception {
    GenericDatumReader<Object> full = new GenericDatumReader<>(writer, writer);
    GenericDatumReader<Object> proj = new GenericDatumReader<>(writer, reader);
    for (int i = 0; i < 5; i++) { pass(full, data); pass(proj, data); }
    double[] f = new double[reps], p = new double[reps], ratio = new double[reps];
    for (int i = 0; i < reps; i++) {
      if (i % 2 == 0) { f[i] = pass(full, data); p[i] = pass(proj, data); }
      else { p[i] = pass(proj, data); f[i] = pass(full, data); }
      ratio[i] = p[i] / f[i];
    }
    Arrays.sort(f); Arrays.sort(p); Arrays.sort(ratio);
    return new double[]{f[reps / 2], p[reps / 2], ratio[reps / 2]};
  }

  static double pass(GenericDatumReader<Object> r, List<byte[]> data) throws Exception {
    BinaryDecoder dec = null; Object reuse = null;
    long t0 = System.nanoTime();
    for (byte[] b : data) { dec = DecoderFactory.get().binaryDecoder(b, dec); reuse = r.read(reuse, dec); }
    return data.size() / ((System.nanoTime() - t0) / 1e9);
  }

  static String name(String path) { return path.isEmpty() ? "Root" : path.replace(".[]", "_items").replace("[]", "items").replace('.', '_'); }

  /** Avro schema for node n; when keep is non-null, only children whose path is in keep are included. */
  static Schema avro(Node n, Set<String> keep) {
    switch (n.kind) {
      case OBJECT -> {
        List<Schema.Field> fields = new ArrayList<>();
        for (var c : n.children.entrySet())
          if (keep == null || keep.contains(c.getValue().path))
            fields.add(new Schema.Field(c.getKey(), avro(c.getValue(), keep), null, (Object) null));
        return Schema.createRecord("R_" + name(n.path), null, "bench", false, fields);
      }
      case LIST -> { return Schema.createArray(avro(n.children.get("[]"), keep)); }
      case MAP -> { return Schema.createMap(Schema.create(Schema.Type.STRING)); }
      case ENUM -> { return Schema.createEnum("E_" + name(n.path), null, "bench", n.enumSymbols); }
      default -> {
        Class<?> c = n.raw;
        if (c == int.class || c == Integer.class) return Schema.create(Schema.Type.INT);
        if (c == long.class || c == Long.class) return Schema.create(Schema.Type.LONG);
        if (c == double.class || c == Double.class) return Schema.create(Schema.Type.DOUBLE);
        if (c == boolean.class || c == Boolean.class) return Schema.create(Schema.Type.BOOLEAN);
        return Schema.create(Schema.Type.STRING);   // String, BigDecimal as plain string
      }
    }
  }

  static Object toAvro(JsonNode v, Schema s) {
    switch (s.getType()) {
      case RECORD -> {
        GenericData.Record rec = new GenericData.Record(s);
        for (Schema.Field f : s.getFields()) rec.put(f.name(), toAvro(v.get(f.name()), f.schema()));
        return rec;
      }
      case ARRAY -> { List<Object> l = new ArrayList<>(); v.forEach(x -> l.add(toAvro(x, s.getElementType()))); return l; }
      case MAP -> { Map<String, Object> m = new LinkedHashMap<>(); v.fields().forEachRemaining(e -> m.put(e.getKey(), e.getValue().asText())); return m; }
      case ENUM -> { return new GenericData.EnumSymbol(s, v.asText()); }
      case INT -> { return v.asInt(); }
      case LONG -> { return v.asLong(); }
      case DOUBLE -> { return v.asDouble(); }
      case BOOLEAN -> { return v.asBoolean(); }
      default -> { return v.isNumber() ? v.decimalValue().toPlainString() : v.asText(); }
    }
  }
}
