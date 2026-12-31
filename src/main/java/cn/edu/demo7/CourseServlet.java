package cn.edu.demo7;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import cn.edu.demo7.dao.CourseDao;
import cn.edu.demo7.dao.SelectionDao;
import cn.edu.demo7.dao.SelectionDao.SelectionResult;
import cn.edu.demo7.dao.DataAccessException;
import cn.edu.demo7.dao.jdbc.JdbcCourseDao;
import cn.edu.demo7.dao.jdbc.JdbcSelectionDao;
import cn.edu.demo7.model.Course;

import static cn.edu.demo7.LoginServlet.*;

/** HTTP/业务层：保留查询、暂选、正式选退课和登录合并规则，数据访问委托给 DAO。 */
public class CourseServlet extends HttpServlet {
    // 依赖 DAO 接口。JDBC 实现承担连接/SQL/事务，Servlet 不直接操作数据库。
    private static final CourseDao COURSE_DAO = new JdbcCourseDao();
    private static final SelectionDao SELECTION_DAO = new JdbcSelectionDao();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        try { handleGet(request, response); }
        catch (DataAccessException error) { databaseUnavailable(response, error); }
    }

    private void handleGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!validPath(request, response)) return;
        boolean courseCatalog = "/api/courses".equals(request.getServletPath());
        boolean guest = draftResource(request) || courseCatalog && "1".equals(request.getParameter("guest"));
        String studentId = guest ? null : LoginSession.requireStudent(request, response, true);
        if (!guest && studentId == null) return;
        String keyword = request.getParameter("keyword");
        keyword = keyword == null ? "" : keyword.strip().toLowerCase(Locale.ROOT);
        Set<String> draft = guest ? GuestCourses.read(request) : Set.of();
        String json = catalog(studentId, draft, keyword, !courseCatalog, memberId(request));
        if (json == null) reply(response, 404, "{\"message\":\"课程或选课记录不存在\"}");
        else reply(response, 200, json);
    }

    // 查询、正式选课和登录合并共用 CourseServlet.class 这一把锁。
    private static synchronized String catalog(String studentId, Set<String> draft, String keyword,
                                                boolean onlySelected, String courseId) {
        Map<String, Set<String>> selections = SELECTION_DAO.findAll();
        Set<String> mine = studentId == null ? draft : selections.getOrDefault(studentId, Set.of());
        StringJoiner items = new StringJoiner(",", "[", "]");
        int selectedCount = 0;
        int credits = 0;
        for (Course course : COURSE_DAO.findAll()) {
            boolean selected = mine.contains(course.id());
            if (selected) {
                selectedCount++;
                credits += course.credits();
            }
            if (courseId != null && !courseId.equals(course.id())) continue;
            if (onlySelected && !selected) continue;
            String searchable = course.id() + course.name() + course.teacher();
            if (courseId == null && !searchable.toLowerCase(Locale.ROOT).contains(keyword)) continue;
            String item = "{\"id\":" + quote(course.id()) + ",\"name\":" + quote(course.name())
                    + ",\"teacher\":" + quote(course.teacher()) + ",\"credits\":" + course.credits()
                    + ",\"time\":" + quote(course.time()) + ",\"capacity\":" + course.capacity()
                    + ",\"remaining\":" + remaining(course, selections)
                    + ",\"selected\":" + selected + "}";
            if (courseId != null) return item;
            items.add(item);
        }
        if (courseId != null) return null;
        return "{\"courses\":" + items + ",\"selectedCount\":" + selectedCount
                + ",\"credits\":" + credits + "}";
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        try { mutate(request, response, "POST"); }
        catch (DataAccessException error) { databaseUnavailable(response, error); }
    }

    @Override
    protected void doPut(HttpServletRequest request, HttpServletResponse response) throws IOException {
        try { mutate(request, response, "PUT"); }
        catch (DataAccessException error) { databaseUnavailable(response, error); }
    }

    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response) throws IOException {
        try { mutate(request, response, "DELETE"); }
        catch (DataAccessException error) { databaseUnavailable(response, error); }
    }

    private void mutate(HttpServletRequest request, HttpServletResponse response, String method) throws IOException {
        request.setCharacterEncoding("UTF-8");
        if (!validPath(request, response)) return;
        boolean collection = memberId(request) == null;
        if ("/api/courses".equals(request.getServletPath())
                || "POST".equals(method) && !collection
                || !"POST".equals(method) && collection) {
            methodNotAllowed(request, response);
            return;
        }
        boolean guest = draftResource(request);
        String studentId = guest ? null : LoginSession.requireStudent(request, response, true);
        if (!guest && studentId == null) return;
        String courseId = memberId(request);
        if ("POST".equals(method)) {
            String type = request.getContentType();
            if (type == null || !"application/x-www-form-urlencoded".equalsIgnoreCase(type.split(";", 2)[0].strip())) {
                reply(response, 415, "{\"message\":\"请使用 URL 编码表单提交 courseId\"}");
                return;
            }
            String[] ids = request.getParameterValues("courseId");
            if (request.getParameter("action") != null || ids == null || ids.length != 1 || ids[0].isBlank()) {
                reply(response, 400, "{\"message\":\"需要唯一的 courseId，不接受 action 参数\"}");
                return;
            }
            courseId = ids[0];
        } else if (request.getContentLengthLong() > 0) {
            reply(response, 400, "{\"message\":\"PUT 和 DELETE 使用路径中的课程编号，不接受请求体\"}");
            return;
        }
        Course course = findCourse(courseId);
        if (course == null) {
            reply(response, 404, "{\"message\":\"课程编号无效\"}");
            return;
        }
        boolean selecting = !"DELETE".equals(method);
        int status = 200;
        String message;
        if (guest) {
            boolean exists = GuestCourses.read(request).contains(course.id());
            if (selecting && exists && "POST".equals(method)) {
                reply(response, 409, "{\"message\":\"请勿重复暂选\"}");
                return;
            }
            if (selecting && !exists && remaining(course) <= 0) {
                reply(response, 409, "{\"message\":\"课程名额已满\"}");
                return;
            }
            GuestCourses.write(request, response, course.id(), selecting);
            if (selecting && !exists) status = 201;
            message = selecting ? "已暂选，登录后确认" : "已取消暂选";
        } else if (selecting) {
            SelectionResult result = selectCourse(studentId, course);
            if (result == SelectionResult.ALREADY_SELECTED) {
                if ("POST".equals(method)) {
                    reply(response, 409, "{\"message\":\"请勿重复选课\"}");
                    return;
                }
            }
            if (result == SelectionResult.FULL) {
                reply(response, 409, "{\"message\":\"课程名额已满\"}");
                return;
            }
            if (result == SelectionResult.ADDED) status = 201;
            message = result == SelectionResult.ADDED ? "选课成功" : "已选课程保持不变";
        } else {
            if (!dropCourse(studentId, course)) {
                reply(response, 404, "{\"message\":\"你尚未选择这门课程\"}");
                return;
            }
            message = "退课成功";
        }
        if (status == 201) {
            response.setHeader("Location", request.getContextPath() + request.getServletPath() + "/" + course.id());
        }
        reply(response, status, "{\"message\":" + quote(message)
                + ",\"courseId\":" + quote(course.id()) + "}");
    }

    @Override
    protected void doOptions(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!validPath(request, response)) return;
        response.setHeader("Allow", allowed(request));
        reply(response, 200, "{}");
    }

    private static boolean draftResource(HttpServletRequest request) {
        return "/api/draft-selections".equals(request.getServletPath());
    }

    private static String memberId(HttpServletRequest request) {
        String path = request.getPathInfo();
        return path == null || "/".equals(path) ? null : path.substring(1);
    }

    private static boolean validPath(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String path = request.getPathInfo();
        if (path == null || "/".equals(path) || path.matches("/[A-Z0-9]{1,20}")) return true;
        reply(response, 404, "{\"message\":\"资源路径无效\"}");
        return false;
    }

    private static String allowed(HttpServletRequest request) {
        if ("/api/courses".equals(request.getServletPath())) return "GET, HEAD, OPTIONS";
        return memberId(request) == null ? "GET, HEAD, POST, OPTIONS" : "GET, HEAD, PUT, DELETE, OPTIONS";
    }

    private static void methodNotAllowed(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setHeader("Allow", allowed(request));
        reply(response, 405, "{\"message\":\"当前资源不支持该 HTTP 方法\"}");
    }

    static synchronized String mergeDraft(String studentId, Set<String> draft) {
        List<String> added = new ArrayList<>();
        List<String> alreadySelected = new ArrayList<>();
        List<String> full = new ArrayList<>();
        int invalid = 0;
        for (String courseId : draft) {
            Course course = findCourse(courseId);
            if (course == null) {
                invalid++;
                continue;
            }
            switch (selectCourse(studentId, course)) {
                case ADDED -> added.add(course.name());
                case ALREADY_SELECTED -> alreadySelected.add(course.name());
                case FULL -> full.add(course.name());
            }
        }
        List<String> results = new ArrayList<>();
        if (!added.isEmpty()) results.add("已确认 " + String.join("、", added));
        if (!alreadySelected.isEmpty()) results.add("原本已选 " + String.join("、", alreadySelected));
        if (!full.isEmpty()) results.add("名额已满，未确认 " + String.join("、", full));
        if (invalid > 0) results.add("已跳过 " + invalid + " 门无效课程");
        return "访客暂选合并结果。 " + String.join("。 ", results) + "。";
    }

    private static Course findCourse(String courseId) {
        return COURSE_DAO.findById(courseId);
    }

    private static synchronized SelectionResult selectCourse(String studentId, Course course) {
        // DAO 在一个事务内检查重复、锁定课程名额并写入，返回值与原实现一致。
        return SELECTION_DAO.select(studentId, course.id());
    }

    private static synchronized boolean dropCourse(String studentId, Course course) {
        return SELECTION_DAO.drop(studentId, course.id());
    }

    private static synchronized int remaining(Course course) {
        return course.capacity() - course.occupied() - SELECTION_DAO.countByCourse(course.id());
    }

    // 一次 GET 使用同一份选课快照，避免显示的已选状态和人数来自不同时刻。
    private static int remaining(Course course, Map<String, Set<String>> selections) {
        long selected = selections.values().stream().filter(ids -> ids.contains(course.id())).count();
        return course.capacity() - course.occupied() - (int) selected;
    }

    private void databaseUnavailable(HttpServletResponse response, DataAccessException error) throws IOException {
        getServletContext().log("PostgreSQL 选课数据访问失败", error);
        reply(response, 503, "{\"code\":\"DATABASE_UNAVAILABLE\",\"message\":\"数据库暂时不可用，请稍后重试\"}");
    }
}
