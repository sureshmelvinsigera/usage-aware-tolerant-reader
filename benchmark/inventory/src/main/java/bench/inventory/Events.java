package bench.inventory;
record Location(String aisle, String shelf, String bin) {}
record Lot(String lotId, int quantity, String expiry) {}
record Supplier(String id, String name, String country) {}
enum Reason { RECEIPT, SALE, DAMAGE, AUDIT }
