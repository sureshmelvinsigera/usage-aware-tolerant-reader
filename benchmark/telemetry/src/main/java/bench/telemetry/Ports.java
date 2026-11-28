package bench.telemetry;
interface TimeSeries { void write(String deviceId, String metric, double value, long timestamp); }
interface Alerts { void raise(String deviceId, String text); }
interface Archive { void store(String deviceId, String json); }
interface MetricsPublisher { void count(String name, double value); }
