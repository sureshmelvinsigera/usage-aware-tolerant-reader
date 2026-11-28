package bench.telemetry;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
/** H2, H3, H6. */
@Component
public class AlertConsumer {
  private final Alerts alerts;
  public AlertConsumer(Alerts alerts) { this.alerts = alerts; }
  @KafkaListener(topics = "readings", groupId = "alerts")
  public void onReading(DeviceReading e) {
    switch (e.severity()) {
      case INFO: break;
      case WARN: alerts.raise(e.deviceId(), "warn " + e.sensor().type()); break;
      case CRITICAL: alerts.raise(e.deviceId(), "critical " + e.sensor().model()); break;
    }
    if (e.battery() != null && e.battery().level() < 10) alerts.raise(e.deviceId(), "battery low");
  }
}
