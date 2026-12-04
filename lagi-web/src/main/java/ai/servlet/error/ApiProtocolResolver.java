package ai.servlet.error;

import javax.servlet.http.HttpServletRequest;

public interface ApiProtocolResolver {

    ApiProtocol resolve(HttpServletRequest request);
}
