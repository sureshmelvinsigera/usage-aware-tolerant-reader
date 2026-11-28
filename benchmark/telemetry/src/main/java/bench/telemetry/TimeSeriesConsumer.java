package bench.telemetry;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
/** H4, H10. */
@Component
public class TimeSeriesConsumer {
  private final TimeSeries series; private final UnitConverter converter;
  public TimeSeriesConsumer(TimeSeries series, UnitConverter converter) { this.series = series; this.converter = converter; }
  @KafkaListener(topics = "readings", groupId = "timeseries")
  public void onReading(DeviceReading e) {
    for (Measurement m : e.measurements()) {
      if (!"good".equals(m.quality())) continue;
      series.write(e.deviceId(), m.name(), converter.toSi(m.value(), e.sensor().unit()), e.timestamp());
    }
  }
}
