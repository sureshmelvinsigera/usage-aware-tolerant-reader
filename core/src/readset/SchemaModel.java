package readset;

import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.introspect.AnnotatedMember;
import com.fasterxml.jackson.databind.introspect.AnnotatedMethod;
import com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.*;
import org.objectweb.asm.Type;

/**
 * The schema tree P(S) of an event type, derived with Jackson's own property introspection,
 * so that path names are exactly the JSON property names.
 * Paths are dot-separated segment lists; list elements use the segment "[]"; the root is "".
 */
public final class SchemaModel {

  public enum Kind { OBJECT, LIST, MAP, ENUM, SCALAR }

  public static final class Node {
    public final String path;
    public final Kind kind;
    public final Class<?> raw;
    public final Map<String, Node> children = new LinkedHashMap<>();
    public final List<String> enumSymbols = new ArrayList<>();
    Node(String path, Kind kind, Class<?> raw) { this.path = path; this.kind = kind; this.raw = raw; }
    public boolean isLeaf() { return kind == Kind.SCALAR || kind == Kind.ENUM || kind == Kind.MAP; }
  }

  public final Node root;
  public final Map<String, Node> byPath = new LinkedHashMap<>();
  /** internal class name -> (method name + descriptor) -> JSON property name. */
  public final Map<String, Map<String, String>> accessors = new HashMap<>();
  private final ObjectMapper mapper;
  private final String appPackagePrefix;

  public SchemaModel(Class<?> payload, ObjectMapper mapper, String appPackagePrefix) {
    this.mapper = mapper;
    this.appPackagePrefix = appPackagePrefix;
    this.root = build("", mapper.getTypeFactory().constructType(payload), new HashSet<>());
  }

  public static String child(String path, String segment) { return path.isEmpty() ? segment : path + "." + segment; }

  public static List<String> segments(String path) {
    return path.isEmpty() ? List.of() : Arrays.asList(path.split("\\."));
  }

  /** Segment-wise prefix: p is r, or an ancestor of r. */
  public static boolean prefix(String p, String r) {
    List<String> a = segments(p), b = segments(r);
    return a.size() <= b.size() && b.subList(0, a.size()).equals(a);
  }

  public Node node(String path) { return byPath.get(path); }

  /** All paths except the root, in tree order. */
  public List<String> paths() {
    List<String> out = new ArrayList<>(byPath.keySet());
    out.remove("");
    return out;
  }

  private Node build(String path, JavaType t, Set<Class<?>> onStack) {
    Class<?> raw = t.getRawClass();
    Node n;
    if (t.isCollectionLikeType() || t.isArrayType()) {
      n = new Node(path, Kind.LIST, raw);
      byPath.put(path, n);
      n.children.put("[]", build(child(path, "[]"), t.getContentType(), onStack));
      return n;
    }
    if (t.isMapLikeType()) { n = new Node(path, Kind.MAP, raw); byPath.put(path, n); return n; }
    if (t.isEnumType()) {
      n = new Node(path, Kind.ENUM, raw);
      for (Object c : raw.getEnumConstants()) n.enumSymbols.add(((Enum<?>) c).name());
      byPath.put(path, n);
      return n;
    }
    if (isScalar(raw) || !raw.getName().startsWith(appPackagePrefix) || onStack.contains(raw)) {
      n = new Node(path, Kind.SCALAR, raw); byPath.put(path, n); return n;
    }
    n = new Node(path, Kind.OBJECT, raw);
    byPath.put(path, n);
    onStack.add(raw);
    BeanDescription bd = mapper.getSerializationConfig().introspect(t);
    Map<String, String> acc = accessors.computeIfAbsent(Type.getInternalName(raw), k -> new HashMap<>());
    for (BeanPropertyDefinition p : bd.findProperties()) {
      AnnotatedMember m = p.getAccessor();
      if (m instanceof AnnotatedMethod am) {
        Method jm = am.getAnnotated();
        acc.put(jm.getName() + Type.getMethodDescriptor(jm), p.getName());
      }
      n.children.put(p.getName(), build(child(path, p.getName()), p.getPrimaryType(), onStack));
    }
    onStack.remove(raw);
    return n;
  }

  private static boolean isScalar(Class<?> c) {
    return c.isPrimitive() || c == String.class || Number.class.isAssignableFrom(c) || c == Boolean.class
        || c == Character.class || c == BigDecimal.class || c == BigInteger.class || c == UUID.class
        || c.getName().startsWith("java.time.");
  }
}
