package ai.servlet.error;
import ai.common.exception.ApiError;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;

public interface ErrorResponseRenderer {
    /** Returns true if this renderer handles the given {@link ApiProtocol}. */
    boolean supports(ApiProtocol protocol);

    /** Renders a standard (non-streaming / pre-commit) HTTP error response. */
    void render(HttpServletResponse response, ApiError error) throws IOException;

    /** Renders a mid-stream SSE error event after HTTP 200 headers have already been committed. */
    void renderStreamError(PrintWriter writer, ApiError error);
}
