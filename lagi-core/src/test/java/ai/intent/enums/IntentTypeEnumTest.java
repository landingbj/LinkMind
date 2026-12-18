package ai.intent.enums;

import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertTrue;

class IntentTypeEnumTest {

    @Test
    void recognizesQuotedFunctionalInstructions() {
        assertTrue(IntentTypeEnum.ESRGAN.matches(Collections.singletonList("\"图像增强\"")));
        assertTrue(IntentTypeEnum.IMAGE_TO_TEXT.matches(Collections.singletonList("“看图说话”")));
        assertTrue(IntentTypeEnum.MMTRACKING.matches(Collections.singletonList("「视频追踪」")));
    }
}
