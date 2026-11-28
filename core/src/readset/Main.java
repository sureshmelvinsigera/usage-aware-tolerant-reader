package readset;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.tree.AnnotationNode;

/**
 * Usage: java readset.Main <classesDir> <appPackagePrefix> <outDir> [timingReps]
 * Writes one read manifest per @KafkaListener to outDir, plus the schema paths of each payload type.
 */
public final class Main {
  public static void main(String[] args) throws Exception {
    Path classes = Paths.get(args[0]);
    String prefix = args[1];
    Path out = Paths.get(args[2]);
    int reps = args.length > 3 ? Integer.parseInt(args[3]) : 0;
    Files.createDirectories(out);
    ObjectMapper json = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    if (reps > 0) {                     // RQ4: in-process extraction time, fresh analysis each run
      long[] times = new long[reps];
      for (int w = 0; w < 3; w++) runOnce(classes, prefix, null, json);
      for (int i = 0; i < reps; i++) { long t0 = System.nanoTime(); runOnce(classes, prefix, null, json); times[i] = System.nanoTime() - t0; }
      Arrays.sort(times);
      System.out.printf(Locale.ROOT, "TIMING_MS median=%.2f min=%.2f max=%.2f%n", times[reps / 2] / 1e6, times[0] / 1e6, times[reps - 1] / 1e6);
      return;
    }
    runOnce(classes, prefix, out, json);
  }

  static void runOnce(Path classes, String prefix, Path out, ObjectMapper json) throws Exception {
    Extractor ex = new Extractor(classes);
    try (URLClassLoader cl = new URLClassLoader(new URL[]{classes.toUri().toURL()}, Main.class.getClassLoader())) {
      for (Extractor.Listener l : ex.listeners()) {
        Class<?> payload = Class.forName(l.payloadInternalName().replace('/', '.'), false, cl);
        SchemaModel schema = new SchemaModel(payload, new ObjectMapper(), prefix);
        Extractor.ReadSet rs = ex.extract(l, schema);
        if (out == null) continue;
        ObjectNode m = json.createObjectNode();
        m.put("consumer", l.consumer());
        m.put("listener", l.method().name);
        m.put("subject", topic(l) + "-value");
        m.put("payloadType", payload.getName());
        ArrayNode reads = m.putArray("reads");
        rs.entries().forEach(reads::add);
        m.putObject("source").put("static", true).put("runtime", false);
        m.put("methodsAnalyzed", ex.methodsAnalyzed);
        ArrayNode paths = m.putArray("schemaPaths");
        schema.paths().forEach(paths::add);
        json.writeValue(out.resolve(l.consumer() + ".json").toFile(), m);
      }
    }
  }

  static String topic(Extractor.Listener l) {
    for (AnnotationNode a : l.method().visibleAnnotations)
      if (a.desc.equals(Extractor.KAFKA_LISTENER) && a.values != null)
        for (int i = 0; i < a.values.size(); i += 2)
          if (a.values.get(i).equals("topics")) return ((List<?>) a.values.get(i + 1)).get(0).toString();
    return "unknown";
  }
}
