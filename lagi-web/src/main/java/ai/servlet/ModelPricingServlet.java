package ai.servlet;

import ai.migrate.service.ModelPricingService;
import ai.sevice.CookieService;
import ai.servlet.dto.LoginRequest;
import com.google.gson.JsonObject;

import javax.servlet.ServletException;
import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/** Authenticated console proxy for the SaaS billing-price administration API. */
public class ModelPricingServlet extends BaseServlet {
    private static final long serialVersionUID = 1L;
    private static final String AUTH_COOKIE = "lagi-auth";

    private final CookieService cookieService = new CookieService();
    private final ModelPricingService pricingService = new ModelPricingService();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String action = lastPathSegment(req);
        LoginRequest credentials = resolveCredentials(req, resp);
        if (credentials == null) {
            return;
        }
        try {
            if ("authorization".equals(action)) {
                ModelPricingService.RemoteResponse remote = pricingService.authorization(credentials);
                if (remote.getStatusCode() == HttpServletResponse.SC_OK) {
                    response(resp, HttpServletResponse.SC_OK, "{\"status\":\"success\",\"data\":true}");
                } else {
                    response(resp, remote.getStatusCode(), remote.getBody());
                }
            } else if ("list".equals(action)) {
                relay(resp, pricingService.list(credentials, req.getParameter("provider"), req.getParameter("modelName"),
                        positiveInt(req.getParameter("page"), 1), positiveInt(req.getParameter("pageSize"), 20)));
            } else if ("models".equals(action)) {
                relay(resp, pricingService.models(credentials, req.getParameter("provider")));
            } else {
                response(resp, HttpServletResponse.SC_NOT_FOUND, "{\"error\":\"resource not found\"}");
            }
        } catch (IOException e) {
            response(resp, HttpServletResponse.SC_BAD_GATEWAY,
                    "{\"error\":\"SaaS pricing service is temporarily unavailable\"}");
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String action = lastPathSegment(req);
        LoginRequest credentials = resolveCredentials(req, resp);
        if (credentials == null) {
            return;
        }
        try {
            JsonObject payload = ModelPricingService.parseJsonObject(requestToJson(req));
            if ("save".equals(action)) {
                relay(resp, pricingService.save(credentials, payload));
            } else if ("delete".equals(action)) {
                relay(resp, pricingService.delete(credentials, payload));
            } else {
                response(resp, HttpServletResponse.SC_NOT_FOUND, "{\"error\":\"resource not found\"}");
            }
        } catch (IOException e) {
            response(resp, HttpServletResponse.SC_BAD_GATEWAY,
                    "{\"error\":\"SaaS pricing service is temporarily unavailable\"}");
        }
    }

    private LoginRequest resolveCredentials(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String value = null;
        Cookie[] cookies = req.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (AUTH_COOKIE.equals(cookie.getName())) {
                    value = cookie.getValue();
                    break;
                }
            }
        }
        if (value == null || value.trim().isEmpty()) {
            response(resp, HttpServletResponse.SC_UNAUTHORIZED, "{\"error\":\"login is required\"}");
            return null;
        }
        try {
            LoginRequest request = cookieService.decodeUser(value);
            if (request.getUsername() == null || request.getUsername().trim().isEmpty()
                    || request.getPassword() == null || request.getPassword().isEmpty()) {
                response(resp, HttpServletResponse.SC_UNAUTHORIZED, "{\"error\":\"login is required\"}");
                return null;
            }
            return request;
        } catch (RuntimeException e) {
            response(resp, HttpServletResponse.SC_UNAUTHORIZED, "{\"error\":\"login is invalid\"}");
            return null;
        }
    }

    private void relay(HttpServletResponse resp, ModelPricingService.RemoteResponse remote) throws IOException {
        response(resp, remote.getStatusCode(), remote.getBody());
    }

    private void response(HttpServletResponse resp, int status, String body) throws IOException {
        resp.setStatus(status);
        resp.setCharacterEncoding("UTF-8");
        resp.setContentType("application/json;charset=UTF-8");
        responsePrint(resp, body);
    }

    private String lastPathSegment(HttpServletRequest req) {
        String uri = req.getRequestURI();
        int slash = uri == null ? -1 : uri.lastIndexOf('/');
        return slash < 0 ? "" : uri.substring(slash + 1);
    }

    private int positiveInt(String value, int fallback) {
        try {
            int parsed = Integer.parseInt(value);
            return parsed > 0 ? parsed : fallback;
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }
}
