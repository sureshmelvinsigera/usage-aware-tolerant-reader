package bench.inventory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
/** H1, H6, H11. */
@Component
public class StockLevelConsumer {
  private final StockStore store;
  private final AdjustmentPolicy strict = new StrictPolicy();
  private final AdjustmentPolicy lenient = new LenientPolicy();
  public StockLevelConsumer(StockStore store) { this.store = store; }
  @KafkaListener(topics = "stock", groupId = "stock-level")
  public void onAdjust(StockAdjusted e) {
    AdjustmentPolicy p = e.manual() ? strict : lenient;
    store.apply(e.sku(), e.warehouseId(), p.effectiveDelta(e));
  }
}
