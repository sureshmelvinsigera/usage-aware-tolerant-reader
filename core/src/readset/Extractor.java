package readset;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import readset.SchemaModel.Kind;

/**
 * Static read-set extraction (ReadSet). Starting from each @KafkaListener method, an abstract
 * interpretation over the bytecode tracks the payload and every value derived from it.
 * Abstract values carry tokens: N(p) the record, list or map at path p; S(p) a scalar read from p;
 * I(p) an iterator over the list at p. Escapes to code outside the application mark paths wholesale.
 */
public final class Extractor {

  static final String KAFKA_LISTENER = "Lorg/springframework/kafka/annotation/KafkaListener;";

  // ---------------------------------------------------------------- abstract values
  record Token(char kind, String path) { public String toString() { return kind + "(" + path + ")"; } }

  static final class PV implements Value {
    final int size; final Set<Token> tokens;
    PV(int size, Set<Token> tokens) { this.size = size; this.tokens = tokens; }
    public int getSize() { return size; }
    boolean tracked() { return !tokens.isEmpty(); }
    @Override public boolean equals(Object o) { return o instanceof PV v && v.size == size && v.tokens.equals(tokens); }
    @Override public int hashCode() { return size * 31 + tokens.hashCode(); }
  }

  static PV untracked(int size) { return new PV(size, Set.of()); }

  // ---------------------------------------------------------------- results
  public static final class ReadSet {
    public final SortedSet<String> exact = new TreeSet<>();
    public final SortedSet<String> wholesale = new TreeSet<>();
    /** Normalized manifest entries: exact paths not covered by a wholesale mark, then marks as "q.*" ("*" for the root). */
    public List<String> entries() {
      List<String> out = new ArrayList<>();
      for (String p : exact) if (wholesale.stream().noneMatch(q -> SchemaModel.prefix(q, p))) out.add(p);
      for (String q : wholesale) if (wholesale.stream().noneMatch(o -> !o.equals(q) && SchemaModel.prefix(o, q)))
        out.add(q.isEmpty() ? "*" : q + ".*");
      return out;
    }
  }

  // ---------------------------------------------------------------- program model
  private final Map<String, ClassNode> classes = new HashMap<>();
  private final Map<String, List<String>> subtypes = new HashMap<>();
  private SchemaModel schema;
  private ReadSet result;
  private final Map<String, Set<Token>> summaries = new HashMap<>();
  private final Set<String> inProgress = new HashSet<>();
  public int methodsAnalyzed;

  public Extractor(Path classesDir) throws IOException {
    try (var files = Files.walk(classesDir)) {
      for (Path f : files.filter(p -> p.toString().endsWith(".class")).toList()) {
        try (InputStream in = Files.newInputStream(f)) {
          ClassNode cn = new ClassNode();
          new ClassReader(in).accept(cn, 0);
          classes.put(cn.name, cn);
        }
      }
    }
    for (ClassNode cn : classes.values()) {
      if (cn.superName != null) subtypes.computeIfAbsent(cn.superName, k -> new ArrayList<>()).add(cn.name);
      for (String i : cn.interfaces) subtypes.computeIfAbsent(i, k -> new ArrayList<>()).add(cn.name);
    }
  }

  public record Listener(ClassNode owner, MethodNode method, int payloadIndex, String payloadInternalName) {
    public String consumer() { return owner.name.substring(owner.name.lastIndexOf('/') + 1); }
  }

  public List<Listener> listeners() {
    List<Listener> out = new ArrayList<>();
    for (ClassNode cn : classes.values()) for (MethodNode mn : cn.methods) {
      if (mn.visibleAnnotations == null || mn.visibleAnnotations.stream().noneMatch(a -> a.desc.equals(KAFKA_LISTENER))) continue;
      Type[] args = Type.getArgumentTypes(mn.desc);
      for (int i = 0; i < args.length; i++)
        if (args[i].getSort() == Type.OBJECT && classes.containsKey(args[i].getInternalName())) {
          out.add(new Listener(cn, mn, i, args[i].getInternalName()));
          break;
        }
    }
    out.sort(Comparator.comparing(Listener::consumer));
    return out;
  }

  public ReadSet extract(Listener l, SchemaModel model) throws AnalyzerException {
    this.schema = model; this.result = new ReadSet(); summaries.clear(); inProgress.clear(); methodsAnalyzed = 0;
    int nParams = Type.getArgumentTypes(l.method.desc).length + ((l.method.access & Opcodes.ACC_STATIC) == 0 ? 1 : 0);
    List<Set<Token>> params = new ArrayList<>();
    for (int i = 0; i < nParams; i++) params.add(Set.of());
    int pos = l.payloadIndex + ((l.method.access & Opcodes.ACC_STATIC) == 0 ? 1 : 0);
    params.set(pos, Set.of(new Token('N', "")));
    analyze(l.owner, l.method, params);
    return result;
  }

  // ---------------------------------------------------------------- recording
  private void readExact(String p) { result.exact.add(p); }
  private void readWholesale(String p) { result.wholesale.add(p); }

  /** A value leaves analyzed code: records and lists become wholesale; scalars were already recorded. */
  private void escape(PV v) {
    if (v == null) return;
    for (Token t : v.tokens) {
      if (t.kind == 'N' || t.kind == 'I') readWholesale(t.path);
      else readExact(t.path);
    }
  }

  /** Token for the value at a child path, recording scalar reads immediately. */
  private Set<Token> valueAt(String path) {
    SchemaModel.Node n = schema.node(path);
    if (n == null) { readWholesale(parentOf(path)); return Set.of(); }
    if (n.isLeaf()) { readExact(path); return Set.of(new Token('S', path)); }
    return Set.of(new Token('N', path));
  }

  private static String parentOf(String p) { int i = p.lastIndexOf('.'); return i < 0 ? "" : p.substring(0, i); }

  // ---------------------------------------------------------------- interprocedural driver
  private Set<Token> analyze(ClassNode owner, MethodNode mn, List<Set<Token>> params) throws AnalyzerException {
    String key = owner.name + "." + mn.name + mn.desc + params;
    Set<Token> cached = summaries.get(key);
    if (cached != null) return cached;
    if (inProgress.contains(key) || mn.instructions.size() == 0) {
      for (Set<Token> p : params) escape(new PV(1, p));   // recursion or no body: be conservative
      return Set.of();
    }
    inProgress.add(key);
    methodsAnalyzed++;
    Interp interp = new Interp(mn, params);
    new Analyzer<>(interp).analyze(owner.name, mn);
    inProgress.remove(key);
    summaries.put(key, interp.returns);
    return interp.returns;
  }

  /** Concrete implementations of owner.name+desc in the application (class-hierarchy analysis). */
  private List<Map.Entry<ClassNode, MethodNode>> targets(MethodInsnNode mi) {
    List<Map.Entry<ClassNode, MethodNode>> out = new ArrayList<>();
    if (mi.getOpcode() == Opcodes.INVOKESTATIC || mi.getOpcode() == Opcodes.INVOKESPECIAL) {
      for (String c = mi.owner; c != null && classes.containsKey(c); c = classes.get(c).superName) {
        MethodNode m = find(classes.get(c), mi.name, mi.desc);
        if (m != null) { if ((m.access & Opcodes.ACC_ABSTRACT) == 0) out.add(Map.entry(classes.get(c), m)); break; }
      }
      return out;
    }
    Deque<String> work = new ArrayDeque<>(List.of(mi.owner));
    Set<String> seen = new HashSet<>();
    while (!work.isEmpty()) {
      String c = work.pop();
      if (!seen.add(c) || !classes.containsKey(c)) continue;
      MethodNode m = find(classes.get(c), mi.name, mi.desc);
      if (m != null && (m.access & Opcodes.ACC_ABSTRACT) == 0) out.add(Map.entry(classes.get(c), m));
      work.addAll(subtypes.getOrDefault(c, List.of()));
    }
    // inherited implementation in an application superclass
    if (out.isEmpty() && classes.containsKey(mi.owner)) {
      for (String c = classes.get(mi.owner).superName; c != null && classes.containsKey(c); c = classes.get(c).superName) {
        MethodNode m = find(classes.get(c), mi.name, mi.desc);
        if (m != null && (m.access & Opcodes.ACC_ABSTRACT) == 0) { out.add(Map.entry(classes.get(c), m)); break; }
      }
    }
    return out;
  }

  private static MethodNode find(ClassNode cn, String name, String desc) {
    for (MethodNode m : cn.methods) if (m.name.equals(name) && m.desc.equals(desc)) return m;
    return null;
  }

  // ---------------------------------------------------------------- the abstract interpreter
  final class Interp extends Interpreter<PV> {
    final BasicInterpreter basic = new BasicInterpreter();
    final Map<Integer, Set<Token>> paramByLocal = new HashMap<>();
    final Set<Token> returns = new HashSet<>();

    Interp(MethodNode mn, List<Set<Token>> params) {
      super(Opcodes.ASM9);
      int local = 0, i = 0;
      if ((mn.access & Opcodes.ACC_STATIC) == 0) { paramByLocal.put(local++, params.get(i++)); }
      for (Type t : Type.getArgumentTypes(mn.desc)) { paramByLocal.put(local, params.get(i++)); local += t.getSize(); }
    }

    private PV fromBasic(BasicValue b, Set<Token> tokens) { return b == null ? null : new PV(b.getSize(), tokens); }
    private BasicValue fake(PV v) { return v.size == 2 ? BasicValue.LONG_VALUE : BasicValue.REFERENCE_VALUE; }

    @Override public PV newValue(Type type) {
      if (type == null) return untracked(1);
      if (type == Type.VOID_TYPE) return null;
      return untracked(type.getSize());
    }
    @Override public PV newParameterValue(boolean isInstanceMethod, int local, Type type) {
      return new PV(type.getSize(), paramByLocal.getOrDefault(local, Set.of()));
    }
    @Override public PV newOperation(AbstractInsnNode insn) throws AnalyzerException {
      return fromBasic(basic.newOperation(insn), Set.of());
    }
    @Override public PV copyOperation(AbstractInsnNode insn, PV v) { return v; }

    @Override public PV unaryOperation(AbstractInsnNode insn, PV v) throws AnalyzerException {
      int op = insn.getOpcode();
      switch (op) {
        case Opcodes.IFNULL, Opcodes.IFNONNULL, Opcodes.INSTANCEOF, Opcodes.MONITORENTER, Opcodes.MONITOREXIT, Opcodes.ARRAYLENGTH -> {
          for (Token t : v.tokens) readExact(t.path);
        }
        case Opcodes.CHECKCAST -> { return new PV(1, v.tokens); }
        case Opcodes.GETFIELD -> {
          for (Token t : v.tokens) if (t.kind != 'S') readWholesale(t.path);   // direct field access on a payload object
          return fromBasic(basic.unaryOperation(insn, fake(v)), Set.of());
        }
        case Opcodes.PUTSTATIC, Opcodes.ATHROW -> escape(v);
        // returns are handled by returnOperation, which passes tokens back to the caller
        case Opcodes.ARETURN, Opcodes.IRETURN, Opcodes.LRETURN, Opcodes.FRETURN, Opcodes.DRETURN -> { return null; }
        case Opcodes.NEWARRAY, Opcodes.ANEWARRAY -> { return fromBasic(basic.unaryOperation(insn, fake(v)), Set.of()); }
        default -> {
          // arithmetic and conversions keep scalar provenance; anything else on a tracked record escapes
          for (Token t : v.tokens) if (t.kind != 'S') readWholesale(t.path);
        }
      }
      BasicValue b = basic.unaryOperation(insn, fake(v));
      return fromBasic(b, scalarsOf(v));
    }

    @Override public PV binaryOperation(AbstractInsnNode insn, PV a, PV b) throws AnalyzerException {
      int op = insn.getOpcode();
      if (op == Opcodes.PUTFIELD) { escape(b); return null; }
      if (op == Opcodes.IF_ACMPEQ || op == Opcodes.IF_ACMPNE) {
        for (Token t : a.tokens) readExact(t.path);
        for (Token t : b.tokens) readExact(t.path);
        return null;
      }
      for (Token t : a.tokens) if (t.kind != 'S') readWholesale(t.path);
      for (Token t : b.tokens) if (t.kind != 'S') readWholesale(t.path);
      Set<Token> s = new HashSet<>(scalarsOf(a)); s.addAll(scalarsOf(b));
      return fromBasic(basic.binaryOperation(insn, fake(a), fake(b)), s);
    }

    @Override public PV ternaryOperation(AbstractInsnNode insn, PV a, PV b, PV c) { escape(c); return null; }

    @Override public void returnOperation(AbstractInsnNode insn, PV v, PV expected) { returns.addAll(v.tokens); }

    @Override public PV merge(PV v, PV w) {
      if (v.size == w.size && v.tokens.containsAll(w.tokens)) return v;
      Set<Token> s = new HashSet<>(v.tokens); s.addAll(w.tokens);
      return new PV(Math.min(v.size, w.size), s);
    }

    @Override public PV naryOperation(AbstractInsnNode insn, List<? extends PV> values) throws AnalyzerException {
      if (insn instanceof InvokeDynamicInsnNode indy) {        // lambdas, string concatenation
        for (PV v : values) escape(v);
        return newValue(Type.getReturnType(indy.desc));
      }
      if (!(insn instanceof MethodInsnNode mi)) {
        for (PV v : values) escape(v);
        return fromBasic(basic.naryOperation(insn, List.of()), Set.of());
      }
      Type ret = Type.getReturnType(mi.desc);
      boolean isStatic = mi.getOpcode() == Opcodes.INVOKESTATIC;
      PV recv = isStatic ? null : values.get(0);
      Set<Token> out = new HashSet<>();
      boolean recvHandled = false;

      if (recv != null && recv.tracked()) {
        recvHandled = true;
        for (Token t : recv.tokens) out.addAll(onReceiver(t, mi, values));
      }
      // arguments (and an unhandled receiver) flow into application code or escape
      boolean anyArgTracked = values.stream().skip(isStatic ? 0 : 1).anyMatch(PV::tracked);
      if (anyArgTracked || (recv != null && !recvHandled && recv.tracked())) {
        if (mi.owner.equals("java/util/Objects") && mi.name.equals("requireNonNull")) {
          for (Token t : values.get(0).tokens) readExact(t.path);
          out.addAll(values.get(0).tokens);
        } else {
          var ts = targets(mi);
          if (ts.isEmpty()) {
            for (int i = isStatic ? 0 : 1; i < values.size(); i++) escape(values.get(i));
          } else if (!recvHandled) {
            List<Set<Token>> params = values.stream().map(v -> v.tokens).collect(Collectors.toList());
            for (var e : ts) out.addAll(analyze(e.getKey(), e.getValue(), params));
          } else {
            // receiver already interpreted; still analyze application targets for tracked arguments
            List<Set<Token>> params = new ArrayList<>();
            params.add(Set.of());
            for (int i = 1; i < values.size(); i++) params.add(values.get(i).tokens);
            for (var e : ts) out.addAll(analyze(e.getKey(), e.getValue(), params));
          }
        }
      }
      if (ret == Type.VOID_TYPE) return null;
      return new PV(ret.getSize(), out);
    }

    /** Semantics of a call whose receiver carries token t. */
    private Set<Token> onReceiver(Token t, MethodInsnNode mi, List<? extends PV> values) throws AnalyzerException {
      if (t.kind == 'S') return Set.of(t);                          // operation on a scalar: derived value
      SchemaModel.Node n = schema.node(t.path);
      if (t.kind == 'I') {
        if (mi.name.equals("hasNext")) { readExact(t.path); return Set.of(); }
        if (mi.name.equals("next")) return valueAt(SchemaModel.child(t.path, "[]"));
        readWholesale(t.path); return Set.of();
      }
      if (n == null) { readWholesale(t.path); return Set.of(); }
      switch (n.kind) {
        case OBJECT -> {
          String prop = schema.accessors.getOrDefault(org.objectweb.asm.Type.getInternalName(n.raw), Map.of())
              .get(mi.name + mi.desc);
          if (prop != null) return valueAt(SchemaModel.child(t.path, prop));
          // other method on the payload class: analyze it with 'this' bound to the record
          var ts = targets(mi);
          if (ts.isEmpty()) { readWholesale(t.path); return Set.of(); }
          List<Set<Token>> params = new ArrayList<>();
          params.add(Set.of(t));
          for (int i = 1; i < values.size(); i++) params.add(values.get(i).tokens);
          Set<Token> out = new HashSet<>();
          for (var e : ts) out.addAll(analyze(e.getKey(), e.getValue(), params));
          return out;
        }
        case LIST -> {
          switch (mi.name) {
            case "iterator", "listIterator" -> { return Set.of(new Token('I', t.path)); }
            case "size", "isEmpty" -> { readExact(t.path); return Set.of(); }
            case "get", "getFirst", "getLast" -> { readExact(t.path); return valueAt(SchemaModel.child(t.path, "[]")); }
            default -> { readWholesale(t.path); return Set.of(); }
          }
        }
        default -> { readExact(t.path); return Set.of(new Token('S', t.path)); }   // map or other leaf
      }
    }

    private Set<Token> scalarsOf(PV v) {
      return v.tokens.stream().filter(t -> t.kind == 'S').collect(Collectors.toSet());
    }
  }
}
