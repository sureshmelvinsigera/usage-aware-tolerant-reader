package bench.orders;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
/** H1, H3, H8, H10, H13. */
@Component
public class BillingConsumer {
  private final InvoiceRepository invoices; private final MetricsPublisher metrics;
  private final AuditLog audit; private final TaxCalculator taxes;
  public BillingConsumer(InvoiceRepository invoices, MetricsPublisher metrics, AuditLog audit, TaxCalculator taxes) {
    this.invoices = invoices; this.metrics = metrics; this.audit = audit; this.taxes = taxes;
  }
  @KafkaListener(topics = "orders", groupId = "billing")
  public void onOrder(OrderPlaced e) {
    long receivedAt = e.placedAt();                       // H13: read, value discarded
    invoices.save(e.orderId(), e.customerId(),
        taxes.withTax(e.total(), e.customer().address().country()), e.currency());
    if (e.discount() != null) metrics.count("orders.discounted", 1);   // H3
    audit.log("billed", e.customer());                    // H8
  }
}
