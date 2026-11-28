package bench.orders;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.Objects;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
/** H9: reflection-based mapping of the whole payload. */
@Component
public class AnalyticsConsumer {
  private final ObjectMapper mapper; private final MetricsPublisher metrics;
  public AnalyticsConsumer(ObjectMapper mapper, MetricsPublisher metrics) { this.mapper = mapper; this.metrics = metrics; }
  @KafkaListener(topics = "orders", groupId = "analytics")
  public void onOrder(OrderPlaced e) {
    @SuppressWarnings("unchecked")
    Map<String, Object> fields = mapper.convertValue(e, Map.class);
    long populated = fields.values().stream().filter(Objects::nonNull).count();
    metrics.count("orders.populatedFields", populated);
  }
}
