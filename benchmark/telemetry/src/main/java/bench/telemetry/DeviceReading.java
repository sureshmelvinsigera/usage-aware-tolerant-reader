package bench.telemetry;
import java.util.List;
import java.util.Map;
public record DeviceReading(String deviceId, String firmware, Sensor sensor, List<Measurement> measurements,
                            Battery battery, Geo geo, Map<String, String> labels, Severity severity,
                            long timestamp, String rawPayload) {}
