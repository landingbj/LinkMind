package ai.servlet.api;

import ai.llm.dao.TokenStatisticsDao;
import ai.llm.pojo.TokenStatisticsOverview;
import ai.llm.pojo.TokenStatisticsRange;
import ai.llm.pojo.TokenStatisticsSummary;
import ai.migrate.service.UserService;
import ai.servlet.BaseServlet;
import ai.sevice.CookieService;
import ai.servlet.dto.LoginRequest;
import ai.servlet.dto.LoginResponse;
import ai.utils.AiGlobal;
import ai.utils.OkHttpUtil;
import ai.utils.OkHttpUtil.HttpPostResult;

import javax.servlet.ServletException;
import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * HTTP API for the authenticated SaaS account's charged LLM usage.
 * <p>
 * {@code GET /v1/token-statistics/overview?range=...} &mdash; total tokens and row count.<br>
 * {@code GET /v1/token-statistics/details?range=...&page=...&pageSize=...} &mdash; paginated rows.<br>
 * {@code GET /v1/token-statistics/guard} &mdash; guard days from earliest token record to today.
 * </p>
 * The backing records are the SaaS billing ledger, not LinkMind's local SQLite statistics.
 */
public class TokenStatisticsApiServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;
    private static final String AUTH_COOKIE = "lagi-auth";
    private static final String BILLING_USAGE_URL = AiGlobal.SAAS_URL + "/saas/api/apikey/listUsage";
    private static final long AUTH_CACHE_TTL_MILLIS = 5 * 60 * 1000L;
    private static final Map<String, AuthenticatedUser> AUTH_CACHE = new ConcurrentHashMap<String, AuthenticatedUser>();

    private final CookieService cookieService = new CookieService();
    private final UserService userService = new UserService();
    private final TokenStatisticsDao localStatisticsDao = new TokenStatisticsDao();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        req.setCharacterEncoding("UTF-8");
        resp.setCharacterEncoding("UTF-8");
        resp.setContentType("application/json;charset=UTF-8");
        String uri = req.getRequestURI();
        if (uri.endsWith("/overview") && "1".equals(req.getParameter("home"))) {
            writeHomeOverview(req, resp);
            return;
        }
        if (uri.endsWith("/guard") && "1".equals(req.getParameter("home"))) {
            writeHomeGuard(resp);
            return;
        }
        AuthenticatedUser user = currentUser(req);
        if (user == null) {
            resp.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            writeErrorJson(resp, "login is required");
            return;
        }
        try {
            if (uri.endsWith("/overview")) {
                writeUsage(req, resp, user, 1, 1);
            } else if (uri.endsWith("/details")) {
                writeUsage(req, resp, user,
                        parsePositiveInt(req.getParameter("page"), 1),
                        parsePositiveInt(req.getParameter("pageSize"), 20));
            } else {
                resp.setStatus(HttpServletResponse.SC_NOT_FOUND);
                writeJson(resp, "{\"error\":\"not found\"}");
            }
        } catch (NumberFormatException e) {
            resp.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            writeErrorJson(resp, "invalid number: " + e.getMessage());
        } catch (IllegalArgumentException e) {
            resp.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            writeErrorJson(resp, e.getMessage());
        }
    }

    /** Homepage's historical local estimate is intentionally separate from SaaS billing. */
    private void writeHomeOverview(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        TokenStatisticsRange range = TokenStatisticsRange.fromQueryParam(req.getParameter("range"));
        TokenStatisticsSummary summary = localStatisticsDao.summarize(range);
        String rangeParam = req.getParameter("range");
        String echo = rangeParam == null || rangeParam.trim().isEmpty() ? "today" : rangeParam.trim();
        TokenStatisticsOverview overview = TokenStatisticsOverview.builder()
                .range(echo)
                .totalTokens(summary.getTotalTokensConsumed())
                .totalSavedTokens(summary.getTotalSavedTokens())
                .dailyAvgTokens(summary.getDailyAvgTokensConsumed())
                .recordCount(summary.getRecordCount())
                .build();
        writeJson(resp, gson.toJson(overview));
    }

    /** Homepage guard-day count based on the earliest local token statistic. */
    private void writeHomeGuard(HttpServletResponse resp) throws IOException {
        writeJson(resp, gson.toJson(localStatisticsDao.guardInfo()));
    }

    private void writeUsage(HttpServletRequest req, HttpServletResponse resp, AuthenticatedUser user,
                            int page, int pageSize) throws IOException {
        long[] bounds = requestedBounds(req);
        Map<String, Object> payload = new HashMap<String, Object>();
        payload.put("username", user.username);
        payload.put("password", user.password);
        payload.put("startTime", bounds[0]);
        payload.put("endTime", bounds[1]);
        payload.put("page", page);
        payload.put("pageSize", pageSize);

        HttpPostResult result = OkHttpUtil.postJsonWithStatus(BILLING_USAGE_URL, gson.toJson(payload), 30);
        if (result.getCode() == HttpServletResponse.SC_OK) {
            writeJson(resp, result.getBody());
            return;
        }
        if (result.getCode() == HttpServletResponse.SC_UNAUTHORIZED) {
            AUTH_CACHE.clear();
            resp.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            writeErrorJson(resp, "login is required");
            return;
        }
        resp.setStatus(HttpServletResponse.SC_BAD_GATEWAY);
        writeErrorJson(resp, "usage ledger is temporarily unavailable");
    }

    private static int parsePositiveInt(String raw, int defaultValue) {
        if (raw == null || raw.isEmpty()) {
            return defaultValue;
        }
        int v = Integer.parseInt(raw.trim());
        if (v < 1) {
            throw new IllegalArgumentException("must be >= 1");
        }
        return v;
    }

    private static long[] requestedBounds(HttpServletRequest req) {
        Long start = parseNonNegativeLong(req.getParameter("startTime"));
        Long end = parseNonNegativeLong(req.getParameter("endTime"));
        if (start != null || end != null) {
            if (start == null || end == null || end <= start) {
                throw new IllegalArgumentException("startTime and endTime must define a valid range");
            }
            return new long[]{start, end};
        }
        TokenStatisticsRange range = TokenStatisticsRange.fromQueryParam(req.getParameter("range"));
        return TokenStatisticsDao.millisBounds(range);
    }

    private static Long parseNonNegativeLong(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        long value = Long.parseLong(raw.trim());
        if (value < 0L) {
            throw new IllegalArgumentException("time must be >= 0");
        }
        return value;
    }

    private AuthenticatedUser currentUser(HttpServletRequest req) {
        Cookie[] cookies = req.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (AUTH_COOKIE.equals(cookie.getName()) && cookie.getValue() != null) {
                try {
                    String cookieValue = cookie.getValue();
                    AuthenticatedUser cached = AUTH_CACHE.get(cookieValue);
                    if (cached != null && cached.expiresAt > System.currentTimeMillis()) {
                        return cached;
                    }
                    LoginRequest credentials = cookieService.decodeUser(cookie.getValue());
                    if (credentials.getUsername() == null || credentials.getUsername().trim().isEmpty()
                            || credentials.getPassword() == null || credentials.getPassword().isEmpty()) {
                        return null;
                    }
                    LoginResponse login = userService.login(credentials);
                    if (login == null || !"success".equalsIgnoreCase(login.getStatus())
                            || login.getData() == null || login.getData().getUserId() == null) {
                        return null;
                    }
                    String userId = login.getData().getUserId().trim();
                    if (userId.isEmpty() || userId.length() > 128) {
                        return null;
                    }
                    AuthenticatedUser authenticated = new AuthenticatedUser(userId,
                            credentials.getUsername().trim(), credentials.getPassword());
                    AUTH_CACHE.put(cookieValue, authenticated);
                    return authenticated;
                } catch (Exception ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    private static final class AuthenticatedUser {
        private final String userId;
        private final String username;
        private final String password;
        private final long expiresAt;

        private AuthenticatedUser(String userId, String username, String password) {
            this.userId = userId;
            this.username = username;
            this.password = password;
            this.expiresAt = System.currentTimeMillis() + AUTH_CACHE_TTL_MILLIS;
        }
    }

    private static void writeJson(HttpServletResponse resp, String json) throws IOException {
        PrintWriter out = resp.getWriter();
        out.print(json);
        out.flush();
    }

    private void writeErrorJson(HttpServletResponse resp, String message) throws IOException {
        Map<String, String> err = new HashMap<>();
        err.put("error", message);
        writeJson(resp, gson.toJson(err));
    }
}
