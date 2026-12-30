package ai.llm.adapter;

import ai.common.exception.RRException;
import ai.llm.utils.LLMErrorConstants;
import com.google.gson.JsonObject;

/** A local request conversion failure. Retrying another key or model would hide it. */
public final class UnsupportedParameterException extends RRException {
    private static final long serialVersionUID = 1L;

    public UnsupportedParameterException(String message) {
        super(LLMErrorConstants.INVALID_REQUEST_ERROR, errorBody(message));
    }

    private static String errorBody(String message) {
        JsonObject error = new JsonObject();
        error.addProperty("error", message);
        return error.toString();
    }
}
