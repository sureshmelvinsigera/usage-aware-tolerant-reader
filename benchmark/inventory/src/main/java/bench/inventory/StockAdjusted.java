package bench.inventory;
import java.util.List;
import java.util.Map;
public record StockAdjusted(String sku, String warehouseId, int delta, Reason reason, Location location,
                            List<Lot> lots, Map<String, String> tags, String operator, Supplier supplier,
                            boolean manual) {}
