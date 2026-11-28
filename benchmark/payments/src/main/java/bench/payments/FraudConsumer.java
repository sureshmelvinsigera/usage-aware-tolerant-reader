package bench.payments;
import java.util.ArrayDeque;
import java.util.Deque;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
/** H3, H12: card record stored in a field and read later. */
@Component
public class FraudConsumer {
  static final class Snapshot { Card card; int score; }
  private final FraudCases cases;
  private final Deque<Snapshot> recent = new ArrayDeque<>();
  public FraudConsumer(FraudCases cases) { this.cases = cases; }
  @KafkaListener(topics = "payments", groupId = "fraud")
  public void onPayment(PaymentCaptured e) {
    if (e.risk() == null) return;                         // H3
    Snapshot s = new Snapshot();
    s.card = e.card();                                    // H12 (record escapes into a field)
    s.score = e.risk().score();
    recent.addFirst(s);
    if (recent.size() > 100) recent.removeLast();
    Snapshot latest = recent.peekFirst();
    if (latest.score > 70) cases.open(e.paymentId(), latest.score, e.risk().reason(), latest.card.country());
  }
}
