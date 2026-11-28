package bench.inventory;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;
@Component
public class ExpiryTracker {
  private final Map<String, String> expiries = new HashMap<>();
  public int track(String lotId, String expiry) { expiries.put(lotId, expiry); return expiry.startsWith("2026") ? 1 : 0; }
}
