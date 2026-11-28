package bench.orders;
interface MessageFormatter { String format(OrderPlaced e); }
class PlainFormatter implements MessageFormatter {
  public String format(OrderPlaced e) { return "Order " + e.orderId() + " with " + e.items().size() + " items"; }
}
class RichFormatter implements MessageFormatter {
  public String format(OrderPlaced e) { return "Dear " + e.customer().name() + ", your order totals " + e.total(); }
}
