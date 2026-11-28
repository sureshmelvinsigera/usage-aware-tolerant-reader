package bench.inventory;
interface StockStore { void apply(String sku, String warehouseId, int delta); }
interface ReorderQueue { void enqueue(String sku, String supplierId, int amount); }
interface AuditLog { void log(String what, Object payload); }
interface MetricsPublisher { void count(String name, double value); }
