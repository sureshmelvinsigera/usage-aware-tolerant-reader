package bench.payments;
import java.util.List;
import java.util.Map;
public record PaymentCaptured(String paymentId, String orderId, Money amount, Method method, Card card,
                              Status status, List<Fee> fees, Map<String, String> metadata,
                              String merchantId, Risk risk) {}
