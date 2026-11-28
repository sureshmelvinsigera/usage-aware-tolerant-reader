package bench.payments;
import java.math.BigDecimal;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
/** H4, H6, H10. */
@Component
public class LedgerConsumer {
  private final Ledger ledger; private final FeeAggregator aggregator;
  public LedgerConsumer(Ledger ledger, FeeAggregator aggregator) { this.ledger = ledger; this.aggregator = aggregator; }
  @KafkaListener(topics = "payments", groupId = "ledger")
  public void onPayment(PaymentCaptured e) {
    String account;
    switch (e.status()) {
      case CAPTURED: account = "revenue"; break;
      case PARTIAL: account = "partial"; break;
      default: return;
    }
    ledger.post(account, e.amount().value(), e.amount().currency(), e.paymentId());
    BigDecimal fees = aggregator.sum(e.fees());
    ledger.post("fees", fees, e.amount().currency(), e.paymentId());
  }
}
