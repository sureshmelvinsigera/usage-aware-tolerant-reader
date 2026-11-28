package bench.payments;
import java.math.BigDecimal;
record Money(BigDecimal value, String currency) {}
record Card(String brand, String last4, String country, int expMonth, int expYear) {}
record Fee(String type, Money amount) {}
record Risk(int score, String reason) {}
enum Method { CARD, BANK, WALLET }
enum Status { CAPTURED, PARTIAL, PENDING }
