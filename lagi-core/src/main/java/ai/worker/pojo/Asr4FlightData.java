package ai.worker.pojo;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class Asr4FlightData {
    private String resPath;
    private String model;
}
