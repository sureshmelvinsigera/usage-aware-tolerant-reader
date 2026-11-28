package bench.orders;
import java.math.BigDecimal;
interface InvoiceRepository { void save(String orderId, String customerId, BigDecimal grossTotal, String currency); }
interface ShipmentRequests { void request(String orderId, String street, String city, String zip, String country, int parcels); }
interface AuditLog { void log(String what, Object payload); }
interface MetricsPublisher { void count(String name, double value); }
interface Notifier { void send(String email, String message); }
