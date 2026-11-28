package bench.orders;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
/** H2, H4, H6, H15. */
@Component
public class ShippingConsumer {
  private final ShipmentRequests shipments;
  public ShippingConsumer(ShipmentRequests shipments) { this.shipments = shipments; }
  @KafkaListener(topics = "orders", groupId = "shipping")
  public void onOrder(OrderPlaced e) {
    if (e.items().isEmpty()) return;                      // H15
    switch (e.channel()) {                                // H6
      case STORE: return;
      case WEB: case MOBILE: case PARTNER: break;
    }
    int parcels = 0;
    for (LineItem item : e.items()) parcels += (item.quantity() + 9) / 10;   // H4
    Address a = e.customer().address();                   // H2
    shipments.request(e.orderId(), a.street(), a.city(), a.zip(), a.country(), parcels);
  }
}
