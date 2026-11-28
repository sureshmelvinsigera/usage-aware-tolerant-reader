package bench.orders;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
/** H7, H11, H14. */
@Component
public class NotificationConsumer {
  private final Notifier notifier;
  private final MessageFormatter plain = new PlainFormatter();
  private final MessageFormatter rich = new RichFormatter();
  public NotificationConsumer(Notifier notifier) { this.notifier = notifier; }
  @KafkaListener(topics = "orders", groupId = "notifications")
  public void onOrder(OrderPlaced e) {
    String priority = e.attributes().get("priority");     // H7
    MessageFormatter f = "high".equals(priority) ? rich : plain;
    String body = f.format(e);                            // H11
    notifier.send(e.customer().email(), body + " via " + e.channel() + " ref " + e.discount());   // H14
  }
}
