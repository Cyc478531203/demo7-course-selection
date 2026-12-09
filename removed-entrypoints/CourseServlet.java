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
        boolean guest = "1".equals(request.getParameter("guest"));
        String studentId = guest ? null : LoginSession.requireStudent(request, response, true);
        if (!guest && studentId == null) return;
        String keyword = request.getParameter("keyword");
        keyword = keyword == null ? "" : keyword.strip().toLowerCase(Locale.ROOT);
        Set<String> draft = guest ? GuestCourses.read(request) : Set.of();
        reply(response, 200, catalog(studentId, draft, keyword));
    }

    // 查询、正式选课和登录合并共用 CourseServlet.class 这一把锁。
    private static synchronized String catalog(String studentId, Set<String> draft, String keyword) {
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
            String searchable = course.id() + course.name() + course.teacher();
            if (!searchable.toLowerCase(Locale.ROOT).contains(keyword)) continue;
            items.add("{\"id\":" + quote(course.id()) + ",\"name\":" + quote(course.name())
                    + ",\"teacher\":" + quote(course.teacher()) + ",\"credits\":" + course.credits()
                    + ",\"time\":" + quote(course.time()) + ",\"capacity\":" + course.capacity()
                    + ",\"remaining\":" + remaining(course, selections)
                    + ",\"selected\":" + selected + "}");
        }
        return "{\"courses\":" + items + ",\"selectedCount\":" + selectedCount
                + ",\"credits\":" + credits + "}";
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        try { handlePost(request, response); }
        catch (DataAccessException error) { databaseUnavailable(response, error); }
    }

    private void handlePost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        request.setCharacterEncoding("UTF-8");
        boolean guest = "1".equals(request.getParameter("guest"));
        String studentId = guest ? null : LoginSession.requireStudent(request, response, true);
        if (!guest && studentId == null) return;
        String action = request.getParameter("action");
        boolean selecting = "select".equals(action);
        if (!selecting && !"drop".equals(action)) {
            reply(response, 400, "{\"message\":\"action 必须为 select 或 drop\"}");
            return;
        }
        Course course = findCourse(request.getParameter("courseId"));
        if (course == null) {
            reply(response, 400, "{\"message\":\"课程编号无效\"}");
            return;
        }
        String message;
        if (guest) {
            if (selecting && remaining(course) <= 0) {
                reply(response, 409, "{\"message\":\"课程名额已满\"}");
                return;
            }
            GuestCourses.write(request, response, course.id(), selecting);
            message = selecting ? "已暂选，登录后确认" : "已取消暂选";
        } else if (selecting) {
            SelectionResult result = selectCourse(studentId, course);
            if (result == SelectionResult.ALREADY_SELECTED) {
                reply(response, 409, "{\"message\":\"请勿重复选课\"}");
                return;
            }
            if (result == SelectionResult.FULL) {
                reply(response, 409, "{\"message\":\"课程名额已满\"}");
                return;
            }
            message = "选课成功";
        } else {
            if (!dropCourse(studentId, course)) {
                reply(response, 409, "{\"message\":\"你尚未选择这门课程\"}");
                return;
            }
            message = "退课成功";
        }
        reply(response, 200, "{\"message\":" + quote(message)
                + ",\"courseId\":" + quote(course.id()) + "}");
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
