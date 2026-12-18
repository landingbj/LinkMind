package ai.multimodal.adapter.impl;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QwenMultimodalAdapterTest {

    @Test
    void visionPayloadContainsMessagesArray() {
        JSONObject payload = QwenMultimodalAdapter.buildVisionPayload(
                "qwen3-vl-plus", "描述图片", "data:image/png;base64,AA==");

        assertTrue(payload.get("messages") instanceof JSONArray);
        JSONArray messages = payload.getJSONArray("messages");
        assertEquals(1, messages.size());
        assertEquals("user", messages.getJSONObject(0).getStr("role"));
    }
}
