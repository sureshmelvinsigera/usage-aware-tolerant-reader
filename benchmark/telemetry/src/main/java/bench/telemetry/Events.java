package bench.telemetry;
record Sensor(String type, String unit, String model) {}
record Measurement(String name, double value, String quality) {}
record Battery(int level, boolean charging) {}
record Geo(double lat, double lon, Double altitude) {}
enum Severity { INFO, WARN, CRITICAL }
