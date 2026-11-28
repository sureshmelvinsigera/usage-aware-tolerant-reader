package bench.orders;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
record Address(String street, String city, String zip, String country) {}
record Customer(String id, String name, String email, Address address, String phone) {}
record LineItem(String sku, int quantity, BigDecimal unitPrice, String description) {}
record Discount(String code, BigDecimal amount) {}
enum Channel { WEB, MOBILE, STORE, PARTNER }
