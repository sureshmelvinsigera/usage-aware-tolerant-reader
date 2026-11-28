package readset.harness;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.*;
import java.lang.reflect.*;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.*;
import java.util.function.UnaryOperator;
import readset.Extractor;
import readset.SchemaModel;
import readset.SchemaModel.Kind;
import readset.SchemaModel.Node;

/**
 * Ground truth G(c) by value mutation. For every schema path p, the decoded value at p is changed
 * in type-preserving ways (null, other scalar values, every other enum symbol, emptied, shortened
 * or extended lists, changed map entries). The event corpus is replayed through a fresh consumer
 * instance; p belongs to G(c) if any mutant changes the consumer's observable behavior: the
 * sequence of calls (with arguments) on its collaborator interfaces, and any exception thrown.
 *
 * Usage: MutationHarness <classesDir> <appPrefix> <outFile> <eventsPerCorpus> <seed>
 */
public final class MutationHarness {

  static final ObjectMapper MAPPER = new ObjectMapper()
      .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)   // tolerant decoding
      .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);

  public static void main(String[] args) throws Exception {
    Path classes = Paths.get(args[0]);
    String prefix = args[1];
    Path outFile = Paths.get(args[2]);
    int k = Integer.parseInt(args[3]);
    long seed = Long.parseLong(args[4]);
    Extractor ex = new Extractor(classes);
    ObjectNode report = MAPPER.createObjectNode();
    try (URLClassLoader cl = new URLClassLoader(new URL[]{classes.toUri().toURL()}, MutationHarness.class.getClassLoader())) {
      for (Extractor.Listener l : ex.listeners()) {
        Class<?> owner = Class.forName(l.owner().name.replace('/', '.'), true, cl);
        Class<?> payload = Class.forName(l.payloadInternalName().replace('/', '.'), true, cl);
        Method listener = Arrays.stream(owner.getDeclaredMethods())
            .filter(m -> m.getName().equals(l.method().name) && org.objectweb.asm.Type.getMethodDescriptor(m).equals(l.method().desc))
            .findFirst().orElseThrow();
        listener.setAccessible(true);
        SchemaModel schema = new SchemaModel(payload, new ObjectMapper(), prefix);
        List<JsonNode> corpus = new Generator(new Random(seed), schema).corpus(k);

        List<String> baseline = replay(owner, listener, payload, corpus);
        ObjectNode c = report.putObject(l.consumer());
        ArrayNode g = c.putArray("G");
        int mutants = 0, changed = 0;
        for (String p : schema.paths()) {
          boolean inG = false;
          for (UnaryOperator<JsonNode> op : operators(schema.node(p))) {
            mutants++;
            List<JsonNode> mutated = new ArrayList<>();
            for (JsonNode e : corpus) mutated.add(applyAt(e.deepCopy(), SchemaModel.segments(p), op));
            if (!replay(owner, listener, payload, mutated).equals(baseline)) { inG = true; changed++; }
          }
          if (inG) g.add(p);
        }
        c.put("mutants", mutants).put("mutantsChangingBehavior", changed).put("events", corpus.size())
         .put("baselineCalls", baseline.size());
        ArrayNode ps = c.putArray("paths");
        schema.paths().forEach(ps::add);
        System.out.printf("%-24s paths=%d mutants=%d G=%d%n", l.consumer(), schema.paths().size(), mutants, g.size());
      }
    }
    MAPPER.writerWithDefaultPrettyPrinter().writeValue(outFile.toFile(), report);
  }

  // ------------------------------------------------------------------ replay
  static List<String> replay(Class<?> owner, Method listener, Class<?> payload, List<JsonNode> events) throws Exception {
    List<String> trace = new ArrayList<>();
    Object consumer = instantiate(owner, trace);
    for (JsonNode e : events) {
      try {
        Object event = MAPPER.treeToValue(e, payload);
        listener.invoke(consumer, event);
      } catch (InvocationTargetException ite) {
        trace.add("EXC:" + ite.getCause().getClass().getSimpleName());
      } catch (Exception decode) {
        trace.add("DECODE:" + decode.getClass().getSimpleName());
      }
    }
    return trace;
  }

  static Object instantiate(Class<?> type, List<String> trace) throws Exception {
    if (type == ObjectMapper.class) return new ObjectMapper();
    if (type.isInterface()) {
      return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, m, a) -> {
        trace.add(type.getSimpleName() + "." + m.getName() + MAPPER.writeValueAsString(a == null ? new Object[0] : a));
        Class<?> r = m.getReturnType();
        if (r == boolean.class) return false;
        if (r.isPrimitive() && r != void.class) return r == double.class ? 0.0 : r == long.class ? 0L : 0;
        return null;
      });
    }
    Constructor<?> ctor = Arrays.stream(type.getDeclaredConstructors())
        .max(Comparator.comparingInt(Constructor::getParameterCount)).orElseThrow();
    ctor.setAccessible(true);
    Object[] deps = new Object[ctor.getParameterCount()];
    for (int i = 0; i < deps.length; i++) deps[i] = instantiate(ctor.getParameterTypes()[i], trace);
    return ctor.newInstance(deps);
  }

  // ------------------------------------------------------------------ mutation operators
  static List<UnaryOperator<JsonNode>> operators(Node n) {
    List<UnaryOperator<JsonNode>> ops = new ArrayList<>();
    ops.add(v -> NullNode.instance);
    switch (n.kind) {
      case SCALAR -> ops.add(MutationHarness::perturb);
      case ENUM -> { for (String s : n.enumSymbols) ops.add(v -> v.isTextual() && v.asText().equals(s) ? v : TextNode.valueOf(s)); }
      case LIST -> {
        ops.add(v -> JsonNodeFactory.instance.arrayNode());
        ops.add(v -> { if (!v.isArray() || v.size() == 0) return v; ArrayNode a = ((ArrayNode) v).deepCopy(); a.remove(0); return a; });
        ops.add(v -> { if (!v.isArray() || v.size() == 0) return v; ArrayNode a = ((ArrayNode) v).deepCopy(); a.add(a.get(a.size() - 1).deepCopy()); return a; });
      }
      case MAP -> {
        ops.add(v -> JsonNodeFactory.instance.objectNode());
        for (String key : Generator.MAP_KEYS.keySet()) {
          ops.add(v -> { if (!v.isObject()) return v; ObjectNode o = ((ObjectNode) v).deepCopy(); o.remove(key); return o; });
          ops.add(v -> { if (!v.isObject() || !v.has(key)) return v; ObjectNode o = ((ObjectNode) v).deepCopy();
                         List<String> dom = Generator.MAP_KEYS.get(key);
                         o.put(key, dom.get((dom.indexOf(o.get(key).asText()) + 1) % dom.size())); return o; });
        }
      }
      case OBJECT -> { }
    }
    return ops;
  }

  static JsonNode perturb(JsonNode v) {
    if (v.isTextual()) return TextNode.valueOf(v.asText() + "_m");
    if (v.isBoolean()) return BooleanNode.valueOf(!v.asBoolean());
    if (v.isIntegralNumber()) return LongNode.valueOf(v.asLong() + 7);
    if (v.isNumber()) return DecimalNode.valueOf(v.decimalValue().add(new java.math.BigDecimal("1.5")));
    return v;
  }

  /** Applies op to every instance of the path (list segments expand to all elements). */
  static JsonNode applyAt(JsonNode root, List<String> segs, UnaryOperator<JsonNode> op) {
    if (segs.isEmpty()) return op.apply(root);
    String s = segs.get(0);
    List<String> rest = segs.subList(1, segs.size());
    if (s.equals("[]")) {
      if (root instanceof ArrayNode a) for (int i = 0; i < a.size(); i++) a.set(i, applyAt(a.get(i), rest, op));
      return root;
    }
    if (root instanceof ObjectNode o && o.has(s)) o.set(s, applyAt(o.get(s), rest, op));
    return root;
  }

  // ------------------------------------------------------------------ corpus generation
  static final class Generator {
    static final Map<String, List<String>> MAP_KEYS = new LinkedHashMap<>();
    static {
      MAP_KEYS.put("priority", List.of("high", "low"));
      MAP_KEYS.put("reorder", List.of("true", "false"));
      MAP_KEYS.put("fleet", List.of("north", "south"));
      MAP_KEYS.put("channel", List.of("web", "app"));
    }
    static final Map<String, List<String>> STRINGS = Map.of(
        "quality", List.of("good", "bad", "fair"),
        "type", List.of("waived", "network", "temp", "humidity"),
        "country", List.of("DE", "FR", "US"),
        "unit", List.of("mV", "kPa", "C"),
        "expiry", List.of("2026-12-01", "2027-03-01"),
        "currency", List.of("EUR", "USD"));
    static final Map<String, int[]> INTS = Map.of(
        "score", new int[]{0, 100}, "level", new int[]{0, 100}, "quantity", new int[]{1, 40},
        "delta", new int[]{-20, 20}, "expMonth", new int[]{1, 12}, "expYear", new int[]{2026, 2030});

    final Random rnd; final SchemaModel schema;
    Generator(Random rnd, SchemaModel schema) { this.rnd = rnd; this.schema = schema; }

    List<JsonNode> corpus(int k) { List<JsonNode> out = new ArrayList<>(); for (int i = 0; i < k; i++) out.add(gen(schema.root, "")); return out; }

    JsonNode gen(Node n, String name) {
      JsonNodeFactory f = JsonNodeFactory.instance;
      switch (n.kind) {
        case OBJECT -> { ObjectNode o = f.objectNode(); n.children.forEach((k, c) -> o.set(k, gen(c, k))); return o; }
        case LIST -> { ArrayNode a = f.arrayNode(); int len = 1 + rnd.nextInt(3); for (int i = 0; i < len; i++) a.add(gen(n.children.get("[]"), name)); return a; }
        case MAP -> { ObjectNode o = f.objectNode(); MAP_KEYS.forEach((k, dom) -> o.put(k, dom.get(rnd.nextInt(dom.size())))); return o; }
        case ENUM -> { return TextNode.valueOf(n.enumSymbols.get(rnd.nextInt(n.enumSymbols.size()))); }
        default -> { return scalar(n.raw, name); }
      }
    }

    JsonNode scalar(Class<?> c, String name) {
      if (c == String.class) {
        List<String> dom = STRINGS.get(name);
        return TextNode.valueOf(dom != null ? dom.get(rnd.nextInt(dom.size())) : name + "-" + rnd.nextInt(1000));
      }
      if (c == boolean.class || c == Boolean.class) return BooleanNode.valueOf(rnd.nextBoolean());
      if (c == int.class || c == Integer.class) { int[] r = INTS.getOrDefault(name, new int[]{0, 1000}); return IntNode.valueOf(r[0] + rnd.nextInt(r[1] - r[0] + 1)); }
      if (c == long.class || c == Long.class) return LongNode.valueOf(1_760_000_000_000L + rnd.nextInt(1_000_000));
      if (c == double.class || c == Double.class || c == java.math.BigDecimal.class)
        return DecimalNode.valueOf(java.math.BigDecimal.valueOf(rnd.nextInt(100_000), 2));
      return TextNode.valueOf(name + "-" + rnd.nextInt(1000));
    }
  }
}
