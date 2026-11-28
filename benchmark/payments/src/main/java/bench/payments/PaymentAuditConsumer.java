package bench.payments;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
/** H5, H8. */
@Component
public class PaymentAuditConsumer {
  private final AuditLog audit; private final MetricsPublisher metrics;
  public PaymentAuditConsumer(AuditLog audit, MetricsPublisher metrics) { this.audit = audit; this.metrics = metrics; }
  @KafkaListener(topics = "payments", groupId = "payment-audit")
  public void onPayment(PaymentCaptured e) {
    audit.log("payment " + e.paymentId(), e.card());     // H8
    double fees = e.fees().stream().mapToDouble(f -> f.amount().value().doubleValue()).sum();   // H5
    metrics.count("payments.fees." + e.method(), fees);
  }
}
