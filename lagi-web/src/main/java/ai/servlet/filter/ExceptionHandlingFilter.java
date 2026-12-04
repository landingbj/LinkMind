package ai.servlet.filter;

import ai.servlet.error.ApiErrorWriter;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

public class ExceptionHandlingFilter implements Filter {
    private ApiErrorWriter errorWriter;

    @Override
    public void init(FilterConfig filterConfig) {
        this.errorWriter = ApiErrorWriter.defaultInstance();
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (!(request instanceof HttpServletRequest) || !(response instanceof HttpServletResponse)) {
            chain.doFilter(request, response);
            return;
        }
        HttpServletRequest httpReq = (HttpServletRequest) request;
        HttpServletResponse httpResp = (HttpServletResponse) response;
        try {
            chain.doFilter(request, response);
        } catch (Throwable ex) {
            if (httpResp.isCommitted()) {
                return;
            }
            errorWriter.write(httpReq, httpResp, ex);
        }
    }

    @Override
    public void destroy() {

    }
}
