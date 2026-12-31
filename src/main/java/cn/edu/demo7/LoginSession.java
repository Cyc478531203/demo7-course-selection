package cn.edu.demo7;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;

/** 一个登录凭据绑定一个 HttpSession，同一学号只保留最近一次登录。 */
final class LoginSession implements HttpSessionBindingListener {
    private static final String ATTRIBUTE = LoginSession.class.getName();
    private static final ConcurrentMap<String, LoginSession> ACTIVE = new ConcurrentHashMap<>();

    private final String studentId;
    private volatile boolean replaced;
    private boolean ended;
    private final Set<AsyncContext> waiting = new HashSet<>();
    private long lastActivity = System.nanoTime();

    private LoginSession(String studentId) {
        this.studentId = studentId;
    }

    static void signIn(HttpServletRequest request, String studentId) {
        signOut(request);
        request.getSession().setAttribute(ATTRIBUTE, new LoginSession(studentId));
    }

    static void signOut(HttpServletRequest request) {
        invalidate(request.getSession(false));
    }

    @Override
    public void valueBound(HttpSessionBindingEvent event) {
        // 同一学号的并发登录按登记顺序替换，旧凭据留下标记供页面识别。
        ACTIVE.compute(studentId, (id, previous) -> {
            if (previous != null) previous.markReplaced();
            return this;
        });
    }

    @Override
    public void valueUnbound(HttpSessionBindingEvent event) {
        // 旧会话退出或过期时，只能移除自己的登记。
        ACTIVE.remove(studentId, this);
        end();
    }

    private synchronized void markReplaced() {
        replaced = true;
        wakeWaiters();
    }

    private synchronized void end() {
        ended = true;
        wakeWaiters();
    }

    static boolean waitForChange(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        LoginSession login = read(session);
        return login != null && login.registerWaiter(request, session.getMaxInactiveInterval());
    }

    private synchronized boolean registerWaiter(HttpServletRequest request, int timeoutSeconds) {
        // 与顶号共用同一把锁，避免在登记等待请求的同时错过通知。
        if (replaced || ended || !isWithinIdleLimit(timeoutSeconds, false)) return false;
        AsyncContext async = request.startAsync();
        async.setTimeout(25_000);
        async.addListener(new AsyncListener() {
            @Override
            public void onTimeout(AsyncEvent event) {
                if (forgetWaiter(async)) dispatch(async);
            }

            @Override
            public void onComplete(AsyncEvent event) {
                forgetWaiter(async);
            }

            @Override
            public void onError(AsyncEvent event) {
                forgetWaiter(async);
            }

            @Override
            public void onStartAsync(AsyncEvent event) {
                // 每条长轮询请求只开启一次异步处理。
            }
        });
        waiting.add(async);
        return true;
    }

    private synchronized boolean forgetWaiter(AsyncContext async) {
        return waiting.remove(async);
    }

    private void wakeWaiters() {
        waiting.forEach(LoginSession::dispatch);
        waiting.clear();
    }

    private static void dispatch(AsyncContext async) {
        try {
            // 交回容器线程，由 LoginServlet 再检查会话并返回结果。
            async.dispatch();
        } catch (IllegalStateException closed) {
            // 浏览器断开后，容器可能已经结束这次请求。
        }
    }

    static String requireStudent(HttpServletRequest request, HttpServletResponse response,
                                 boolean recordActivity) throws IOException {
        HttpSession session = request.getSession(false);
        LoginSession login = read(session);
        if (login != null) {
            if (login.replaced) {
                LoginServlet.reply(response, 401,
                        "{\"code\":\"SESSION_REPLACED\",\"message\":\"账号已在其他会话登录，请重新登录\"}");
                return null;
            }
            if (login.isWithinIdleLimit(session.getMaxInactiveInterval(), recordActivity)) {
                return login.studentId;
            }
            invalidate(session);
        }
        LoginServlet.reply(response, 401, "{\"code\":\"LOGIN_REQUIRED\",\"message\":\"请先登录\"}");
        return null;
    }

    private synchronized boolean isWithinIdleLimit(int timeoutSeconds, boolean recordActivity) {
        // Tomcat 会把轮询也算作请求，这里单独按最后一次非轮询请求计算空闲时间。
        long now = System.nanoTime();
        if (timeoutSeconds > 0 && now - lastActivity >= TimeUnit.SECONDS.toNanos(timeoutSeconds)) {
            return false;
        }
        if (recordActivity) lastActivity = now;
        return true;
    }

    static String auditStudent(HttpServletRequest request) {
        LoginSession login = read(request.getSession(false));
        return login == null ? null : login.studentId;
    }

    private static LoginSession read(HttpSession session) {
        if (session == null) return null;
        try {
            return (LoginSession) session.getAttribute(ATTRIBUTE);
        } catch (IllegalStateException expired) {
            return null;
        }
    }

    private static void invalidate(HttpSession session) {
        if (session == null) return;
        try {
            session.invalidate();
        } catch (IllegalStateException expired) {
            // 并发请求或容器已结束该会话。
        }
    }
}
