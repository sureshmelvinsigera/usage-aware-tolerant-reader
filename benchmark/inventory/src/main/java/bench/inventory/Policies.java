package bench.inventory;
interface AdjustmentPolicy { int effectiveDelta(StockAdjusted e); }
class StrictPolicy implements AdjustmentPolicy {
  public int effectiveDelta(StockAdjusted e) {
    switch (e.reason()) {
      case DAMAGE: return -Math.abs(e.delta());
      case AUDIT: return 0;
      default: return e.delta();
    }
  }
}
class LenientPolicy implements AdjustmentPolicy {
  public int effectiveDelta(StockAdjusted e) { return e.delta(); }
}
