package bench.payments;
import java.math.BigDecimal;
interface Ledger { void post(String account, BigDecimal value, String currency, String reference); }
interface FraudCases { void open(String paymentId, int score, String reason, String cardCountry); }
interface AuditLog { void log(String what, Object payload); }
interface MetricsPublisher { void count(String name, double value); }
