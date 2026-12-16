package cn.edu.demo7;

import cn.edu.demo7.dao.DataAccessException;
import cn.edu.demo7.dao.SelectionDao.SelectionResult;
import cn.edu.demo7.dao.jdbc.JdbcCourseDao;
import cn.edu.demo7.dao.jdbc.JdbcSelectionDao;
import cn.edu.demo7.db.Database;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** 不使用测试框架，直接对真正的 PostgreSQL 执行回归检查。只允许连接隔离检查库。 */
public final class DaoCheck {
    private static int checks;
    private static final JdbcSelectionDao dao = new JdbcSelectionDao();

    public static void main(String[] args) throws Exception {
        if (!"jdbc:postgresql://127.0.0.1:55432/demo7_check".equals(System.getProperty("demo7.db.url"))) {
            throw new IllegalStateException("检查程序只允许使用 demo7_check，不允许清理正式演示库");
        }
        String mode = args.length == 0 ? "all" : args[0];
        if ("cleanup".equals(mode)) { clear(); return; }
        if ("seed-deadline".equals(mode)) {
            clear();
            check(dao.select("20260001", "CS102").result() == SelectionResult.ADDED, "为截止后退课准备一条已选记录");
            return;
        }
        if ("closed".equals(mode)) {
            check(dao.select("20260001", "CS101").result() == SelectionResult.CLOSED, "DAO 独立拒绝截止后的数据库写入");
            check(dao.countByCourse("CS101") == 0, "截止后没有插入记录");
            System.out.println("PASS DAO deadline: " + checks + " checks");
            return;
        }
        if ("read".equals(mode)) {
            check(dao.findAll().get("20260001").containsKey("CS102"), "跨 JVM 重启后选课仍保留");
            System.out.println("PASS persistence: " + checks + " check");
            return;
        }
        var courses = new JdbcCourseDao();
        check(courses.findAll().size() == 5, "保持五门课程");
        var java = courses.findById("CS101");
        check(java.name().equals("Java 程序设计") && java.teacher().equals("陈老师"), "中文字段不变");
        check(java.capacity() == 5 && java.occupied() == 2 && java.credits() == 3, "课程规则不变");
        check(courses.findById("' OR 1=1 --") == null, "参数化查询不会变成 SQL 指令");
        clear();
        check(dao.findAll().isEmpty(), "检查库初始为空");
        check(dao.select("20260001", "CS101").result() == SelectionResult.ADDED, "选课落库");
        check(dao.select("20260001", "CS101").result() == SelectionResult.ALREADY_SELECTED, "重复选课结果不变");
        check(dao.countByCourse("CS101") == 1, "重复请求只保留一条");
        check(dao.findAll().get("20260001").containsKey("CS101"), "按学生恢复选课集合");
        try (var connection = Database.connect(); var s = connection.createStatement();
             var rows = s.executeQuery("SELECT selected_at FROM demo7_selection WHERE course_id='CS101'")) {
            check(rows.next() && rows.getTimestamp(1) != null, "保存选课时间");
        }
        long selectionId = dao.findAll().get("20260001").get("CS101");
        check(!dao.drop("20260002", selectionId), "不能退掉别人的课程");
        check(!dao.drop("' OR 1=1 --", selectionId), "删除同样使用参数化 SQL");
        check(dao.drop("20260001", selectionId), "退课删除记录");
        check(!dao.drop("20260001", selectionId), "重复退课返回未选");
        check(dao.select("20260001", "CS105").result() == SelectionResult.FULL, "初始已满课程不可选");
        boolean failed = false;
        try { dao.select("UNKNOWN", "CS104"); } catch (DataAccessException expected) { failed = true; }
        check(failed && dao.countByCourse("CS104") == 0, "外键异常回滚，不消耗名额");
        check(dao.select("20260001", "CS104").result() == SelectionResult.ADDED, "回滚后锁和连接释放");
        check(dao.drop("20260001", dao.findAll().get("20260001").get("CS104")), "名额释放");
        for (int round = 0; round < 5; round++) {
            CountDownLatch ready = new CountDownLatch(2), start = new CountDownLatch(1);
            try (var workers = Executors.newFixedThreadPool(2)) {
                var first = workers.submit(() -> {
                    ready.countDown(); start.await();
                    return new JdbcSelectionDao().select("20260001", "CS104").result();
                });
                var second = workers.submit(() -> {
                    ready.countDown(); start.await();
                    return new JdbcSelectionDao().select("20260002", "CS104").result();
                });
                check(ready.await(5, TimeUnit.SECONDS), "并发任务就绪");
                start.countDown();
                var results = List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
                check(results.contains(SelectionResult.ADDED) && results.contains(SelectionResult.FULL),
                        "不同 DAO 实例竞争最后一席，一个成功一个满员");
                check(dao.countByCourse("CS104") == 1, "数据库最终人数没有超额");
                String winner = results.getFirst() == SelectionResult.ADDED ? "20260001" : "20260002";
                dao.drop(winner, dao.findAll().get(winner).get("CS104"));
            }
        }
        check(dao.select("20260001", "CS101").result() == SelectionResult.ADDED, "为约束检查准备记录");
        checkConstraint("INSERT INTO demo7_selection(student_id,course_id) VALUES ('20260001','CS101')", "23505");
        checkConstraint("INSERT INTO demo7_selection(student_id,course_id) VALUES ('20260001','MISSING')", "23503");
        checkConstraint("UPDATE demo7_course SET occupied=capacity+1 WHERE course_id='CS101'", "23514");
        clear();
        check(dao.select("20260001", "CS102").result() == SelectionResult.ADDED, "保留跨进程持久化检查记录");
        System.out.println("PASS DAO: " + checks + " checks, real PostgreSQL transactions/constraints/concurrency");
    }

    private static void checkConstraint(String sql, String expectedState) throws Exception {
        try (var connection = Database.connect(); var statement = connection.createStatement()) {
            try { statement.executeUpdate(sql); throw new AssertionError("预期数据库拒绝非法数据"); }
            catch (java.sql.SQLException error) { check(expectedState.equals(error.getSQLState()), "数据库约束 " + expectedState); }
        }
    }

    private static void clear() throws Exception {
        try (var connection = Database.connect(); var statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM demo7_selection");
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
}
