package bench.inventory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
/** H8, H14 (record in string concatenation). */
@Component
public class InventoryAuditConsumer {
  private final AuditLog audit;
  public InventoryAuditConsumer(AuditLog audit) { this.audit = audit; }
  @KafkaListener(topics = "stock", groupId = "inventory-audit")
  public void onAdjust(StockAdjusted e) {
    audit.log("adjust " + e.sku() + " at " + e.location() + " by " + e.operator(), e.supplier());
  }
}
