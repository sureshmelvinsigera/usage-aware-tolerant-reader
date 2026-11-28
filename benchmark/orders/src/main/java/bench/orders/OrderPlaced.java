package bench.orders;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
public record OrderPlaced(String orderId, String customerId, Customer customer, List<LineItem> items,
                          BigDecimal total, String currency, Channel channel, Discount discount,
                          Map<String, String> attributes, String legacyChannelCode, long placedAt) {}
