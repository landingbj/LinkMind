package ai.servlet.filter;

import ai.common.lifecycle.LinkMindLifecycle;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/** Blocks new business writes and model calls while the box updater is active. */
public class MaintenanceGateFilter implements Filter {
    @Override
    public void init(FilterConfig filterConfig) {
        // No mutable configuration: the updater controls only its read-only marker.
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (!(request instanceof HttpServletRequest) || !(response instanceof HttpServletResponse)) {
            chain.doFilter(request, response);
            return;
        }
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;
        if (!isBusinessRequest(httpRequest)) {
            chain.doFilter(request, response);
            return;
        }
        if (!LinkMindLifecycle.tryAcquireBusinessRequest()) {
            reject(httpResponse);
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            LinkMindLifecycle.releaseBusinessRequest();
        }
    }

    @Override
    public void destroy() {
        // Lifecycle shutdown is owned by the embedded server hook.
    }

    private boolean isBusinessRequest(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path == null || "/health".equals(path)) {
            return false;
        }
        String method = request.getMethod();
        if ("POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method)
                || "PATCH".equalsIgnoreCase(method) || "DELETE".equalsIgnoreCase(method)) {
            return true;
        }
        return path.endsWith("/v1/chat/completions") || path.endsWith("/v1/messages")
                || path.endsWith("/chat/completions") || path.endsWith("/messages");
    }

    private void reject(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        response.setHeader("Retry-After", "30");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"error\":{\"code\":\"LINKMIND_MAINTENANCE\",\"message\":\"LinkMind is temporarily unavailable for maintenance.\"}}");
    }
}
