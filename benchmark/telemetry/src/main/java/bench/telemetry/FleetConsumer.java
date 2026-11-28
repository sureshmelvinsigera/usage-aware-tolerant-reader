package bench.telemetry;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
/** H5, H7. */
@Component
public class FleetConsumer {
  private final MetricsPublisher metrics;
  public FleetConsumer(MetricsPublisher metrics) { this.metrics = metrics; }
  @KafkaListener(topics = "readings", groupId = "fleet")
  public void onReading(DeviceReading e) {
    String fleet = e.labels().get("fleet");
    long bad = e.measurements().stream().filter(m -> "bad".equals(m.quality())).count();
    metrics.count("fleet." + fleet + ".bad", bad);
  }
}
