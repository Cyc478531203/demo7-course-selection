package cn.edu.demo7;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/** 记录 HTTP 操作的最终结果。认证和选课时间规则由业务代码负责。 */
public final class OperationLogFilter implements Filter {
    static final String RESOURCE_ID = OperationLogFilter.class.getName() + ".resourceId";
    private static final Logger LOG = Logger.getLogger(OperationLogFilter.class.getName());

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        var httpRequest = (HttpServletRequest) request;
        var httpResponse = (HttpServletResponse) response;
        String method = safe(httpRequest.getMethod(), "[A-Z]{1,20}");
        String path = auditPath(httpRequest);
        String studentBefore = LoginSession.auditStudent(httpRequest);
        long start = System.nanoTime();
        boolean failed = true;
        try {
            chain.doFilter(request, response);
            failed = false;
        } finally {
            if (!failed && httpRequest.isAsyncStarted()) {
                AsyncContext async = httpRequest.getAsyncContext();
                async.addListener(new AsyncListener() {
                    @Override public void onComplete(AsyncEvent event) {
                        write(httpRequest, method, path, studentBefore, httpResponse.getStatus(), start);
                    }
                    @Override public void onTimeout(AsyncEvent event) {}
                    @Override public void onError(AsyncEvent event) {}
                    @Override public void onStartAsync(AsyncEvent event) {
                        event.getAsyncContext().addListener(this);
                    }
                });
            } else {
                int status = httpResponse.getStatus();
                write(httpRequest, method, path, studentBefore, failed && status < 400 ? 500 : status, start);
            }
        }
    }

    private static String auditPath(HttpServletRequest request) {
        // Servlet 映射和值经白名单处理，不写入查询串、路径参数或任意用户输入。
        String path = request.getServletPath();
        if (path == null || !path.matches("/api/(sessions|courses|selections|draft-selections)")) {
            return path != null && path.matches("/(|index\\.html|courses\\.html|style\\.css|common\\.js|courses\\.js|login\\.js)")
                    ? path : "(other)";
        }
        String member = request.getPathInfo();
        return member == null || "/".equals(member) ? path : path + safe(member, "/(?:current|[A-Z0-9]{1,20})");
    }

    private static void write(HttpServletRequest request, String method, String path, String before,
                              int status, long start) {
        String after = LoginSession.auditStudent(request);
        String student = safe(after == null ? before : after, "[0-9]{8}");
        Object target = request.getAttribute(RESOURCE_ID);
        LOG.info(() -> "operation time=" + Instant.now() + " student=" + student + " method=" + method
                + " path=" + path + " resource=" + safe(target instanceof String id ? id : null, "[A-Z0-9]{1,20}")
                + " status=" + status + " durationMs=" + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
    }

    private static String safe(String value, String pattern) {
        return value != null && value.matches(pattern) ? value : "-";
    }
}
