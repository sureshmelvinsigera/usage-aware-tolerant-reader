package readset;

import java.util.*;

/** The safety rule. conflict(p, r) holds iff p is a prefix of base(r), or r = q* and q is a prefix of p. */
public final class Gate {
  public record Read(String base, boolean wholesale) {
    public static Read parse(String entry) {
      if (entry.equals("*")) return new Read("", true);
      if (entry.endsWith(".*")) return new Read(entry.substring(0, entry.length() - 2), true);
      return new Read(entry, false);
    }
  }

  public static boolean conflict(String p, Read r) {
    return SchemaModel.prefix(p, r.base()) || (r.wholesale() && SchemaModel.prefix(r.base(), p));
  }

  /** B(c): the schema paths the consumer decodes, which is also its projected reader schema. */
  public static Set<String> blocked(SchemaModel schema, List<String> entries) {
    List<Read> reads = entries.stream().map(Read::parse).toList();
    Set<String> b = new LinkedHashSet<>();
    for (String p : schema.paths()) if (reads.stream().anyMatch(r -> conflict(p, r))) b.add(p);
    return b;
  }
}
