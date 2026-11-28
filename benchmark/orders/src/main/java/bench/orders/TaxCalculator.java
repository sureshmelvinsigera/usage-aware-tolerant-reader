package bench.orders;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;
@Component
public class TaxCalculator {
  public BigDecimal withTax(BigDecimal net, String country) {
    BigDecimal rate = switch (country) {
      case "DE" -> new BigDecimal("1.19");
      case "FR" -> new BigDecimal("1.20");
      default -> BigDecimal.ONE;
    };
    return net.multiply(rate);
  }
}
