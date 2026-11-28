package bench.inventory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
/** H2, H4, H7, H15. */
@Component
public class ReorderConsumer {
  private final ReorderQueue queue;
  public ReorderConsumer(ReorderQueue queue) { this.queue = queue; }
  @KafkaListener(topics = "stock", groupId = "reorder")
  public void onAdjust(StockAdjusted e) {
    if (!"true".equals(e.tags().get("reorder"))) return;  // H7
    if (e.lots().isEmpty()) return;                        // H15
    int onHand = 0;
    for (Lot lot : e.lots()) onHand += lot.quantity();     // H4
    if (onHand < 50) queue.enqueue(e.sku(), e.supplier().id(), 100 - onHand);   // H2
  }
}
