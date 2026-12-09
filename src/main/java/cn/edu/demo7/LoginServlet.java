package cn.edu.demo7;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import cn.edu.demo7.dao.DataAccessException;

/** 登录、会话查询、退出：账号直接写在代码中。 */
public class LoginServlet extends HttpServlet {
    private static final Map<String, String> STUDENTS = Map.of(
            "20260001", "张同学", "20260002", "李同学");

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        boolean wait = "1".equals(request.getParameter("wait"));
        if (wait && request.getDispatcherType() != DispatcherType.ASYNC
                && LoginSession.waitForChange(request)) return;
        boolean recordActivity = !wait && !"1".equals(request.getParameter("check"));
        String studentId = LoginSession.requireStudent(request, response, recordActivity);
        if (studentId == null) return;
        reply(response, 200, "{\"studentId\":" + quote(studentId)
                + ",\"name\":" + quote(STUDENTS.get(studentId)) + "}");
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        request.setCharacterEncoding("UTF-8");
        String action = request.getParameter("action");
        if ("logout".equals(action)) {
            LoginSession.signOut(request);
            reply(response, 200, "{\"message\":\"已退出登录\"}");
            return;
        }
        if (action != null && !"login".equals(action)) {
            reply(response, 400, "{\"message\":\"无效的操作\"}");
            return;
        }
        String studentId = request.getParameter("studentId");
        if (studentId == null || !STUDENTS.containsKey(studentId)
                || !"demo123".equals(request.getParameter("password"))) {
            reply(response, 401, "{\"message\":\"学号或密码错误\"}");
            return;
        }
        LoginSession.signIn(request, studentId);
        Set<String> draft = GuestCourses.read(request);
        String mergeMessage = "";
        if (!draft.isEmpty()) {
            try {
                mergeMessage = CourseServlet.mergeDraft(studentId, draft);
            } catch (DataAccessException error) {
                // 数据库故障时不清除暂选 Cookie，恢复后重试仍可继续确认。
                getServletContext().log("登录合并暂选失败", error);
                reply(response, 503, "{\"code\":\"DATABASE_UNAVAILABLE\",\"message\":\"数据库暂时不可用，请稍后重试\"}");
                return;
            }
            for (String courseId : draft) GuestCourses.write(request, response, courseId, false);
        }
        reply(response, 200, "{\"message\":\"登录成功\",\"name\":"
                + quote(STUDENTS.get(studentId)) + ",\"mergeMessage\":" + quote(mergeMessage) + "}");
    }

    // 统一返回 JSON；不依赖第三方 JSON 库。
    static void reply(HttpServletResponse response, int status, String json) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write(json);
    }

    static String quote(String value) {
        StringBuilder result = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            switch (c) {
                case '"' -> result.append("\\\"");
                case '\\' -> result.append("\\\\");
                case '\n' -> result.append("\\n");
                case '\r' -> result.append("\\r");
                case '\t' -> result.append("\\t");
                default -> {
                    if (c < 32) result.append(String.format("\\u%04x", (int) c));
                    else result.append(c);
                }
            }
        }
        return result.append('"').toString();
    }
}
