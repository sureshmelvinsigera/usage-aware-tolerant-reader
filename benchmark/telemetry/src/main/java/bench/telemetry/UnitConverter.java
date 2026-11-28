package bench.telemetry;
import org.springframework.stereotype.Component;
@Component
public class UnitConverter {
  public double toSi(double value, String unit) {
    switch (unit) {
      case "mV": return value / 1000.0;
      case "kPa": return value * 1000.0;
      default: return value;
    }
  }
}
