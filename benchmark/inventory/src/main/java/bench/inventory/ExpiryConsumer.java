package bench.inventory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
/** H4, H10, H12 (scalars stored by a helper). */
@Component
public class ExpiryConsumer {
  private final MetricsPublisher metrics; private final ExpiryTracker tracker;
  public ExpiryConsumer(MetricsPublisher metrics, ExpiryTracker tracker) { this.metrics = metrics; this.tracker = tracker; }
  @KafkaListener(topics = "stock", groupId = "expiry")
  public void onAdjust(StockAdjusted e) {
    int expiringSoon = 0;
    for (Lot lot : e.lots()) expiringSoon += tracker.track(lot.lotId(), lot.expiry());
    metrics.count("expiring." + e.warehouseId(), expiringSoon);
  }
}
