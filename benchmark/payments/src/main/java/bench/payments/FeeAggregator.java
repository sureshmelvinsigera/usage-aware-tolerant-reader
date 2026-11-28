package bench.payments;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Component;
@Component
public class FeeAggregator {
  public BigDecimal sum(List<Fee> fees) {
    BigDecimal total = BigDecimal.ZERO;
    for (Fee f : fees) {
      if ("waived".equals(f.type())) continue;
      total = total.add(f.amount().value());
    }
    return total;
  }
}
