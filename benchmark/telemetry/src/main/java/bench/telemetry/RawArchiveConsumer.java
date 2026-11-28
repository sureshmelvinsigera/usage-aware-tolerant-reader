package bench.telemetry;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
/** H9 (reflective serialization), H12 (scalar stored in a field). */
@Component
public class RawArchiveConsumer {
  private final ObjectMapper mapper; private final Archive archive;
  private String lastFirmware;
  public RawArchiveConsumer(ObjectMapper mapper, Archive archive) { this.mapper = mapper; this.archive = archive; }
  @KafkaListener(topics = "readings", groupId = "raw-archive")
  public void onReading(DeviceReading e) throws JsonProcessingException {
    lastFirmware = e.firmware();
    archive.store(e.deviceId(), mapper.writeValueAsString(e));
  }
}
