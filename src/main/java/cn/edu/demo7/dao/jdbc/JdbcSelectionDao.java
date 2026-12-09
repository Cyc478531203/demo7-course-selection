package cn.edu.demo7.dao.jdbc;

import cn.edu.demo7.dao.SelectionDao;
import cn.edu.demo7.db.Database;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** JDBC DAO：正式选课记录的增删查全部集中在这里，Servlet 中不出现 SQL。 */
public final class JdbcSelectionDao implements SelectionDao {
    @Override
    public Map<String, Set<String>> findAll() {
        try (var connection = Database.connect();
             var statement = connection.prepareStatement("SELECT student_id, course_id FROM demo7_selection");
             var rows = statement.executeQuery()) {
            Map<String, Set<String>> selections = new HashMap<>();
            while (rows.next()) selections.computeIfAbsent(rows.getString("student_id"),
                    id -> new HashSet<>()).add(rows.getString("course_id"));
            return selections;
        } catch (SQLException error) { throw Database.failure(error); }
    }

    @Override
    public int countByCourse(String courseId) {
        try (var connection = Database.connect()) { return count(connection, courseId); }
        catch (SQLException error) { throw Database.failure(error); }
    }

    @Override
    public SelectionResult select(String studentId, String courseId) {
        try (var connection = Database.connect()) {
            connection.setAutoCommit(false);
            try {
                int freeSeats = lockCourse(connection, courseId);
                // 保留原逻辑的判断顺序：先检查重复，再检查是否已满。
                try (var duplicate = connection.prepareStatement(
                        "SELECT 1 FROM demo7_selection WHERE student_id = ? AND course_id = ?")) {
                    duplicate.setString(1, studentId);
                    duplicate.setString(2, courseId);
                    try (var rows = duplicate.executeQuery()) {
                        if (rows.next()) { connection.commit(); return SelectionResult.ALREADY_SELECTED; }
                    }
                }
                if (count(connection, courseId) >= freeSeats) {
                    connection.commit();
                    return SelectionResult.FULL;
                }
                try (var insert = connection.prepareStatement(
                        "INSERT INTO demo7_selection (student_id, course_id) VALUES (?, ?)")) {
                    insert.setString(1, studentId);
                    insert.setString(2, courseId);
                    insert.executeUpdate();
                }
                connection.commit();
                return SelectionResult.ADDED;
            } catch (SQLException error) { connection.rollback(); throw error; }
        } catch (SQLException error) { throw Database.failure(error); }
    }

    @Override
    public boolean drop(String studentId, String courseId) {
        try (var connection = Database.connect()) {
            connection.setAutoCommit(false);
            try {
                lockCourse(connection, courseId);
                try (var delete = connection.prepareStatement(
                        "DELETE FROM demo7_selection WHERE student_id = ? AND course_id = ?")) {
                    delete.setString(1, studentId);
                    delete.setString(2, courseId);
                    boolean removed = delete.executeUpdate() == 1;
                    connection.commit();
                    return removed;
                }
            } catch (SQLException error) { connection.rollback(); throw error; }
        } catch (SQLException error) { throw Database.failure(error); }
    }

    /** 选课、退课都先锁同一课程行，数据库层保证多个线程/应用不会抢走同一个名额。 */
    private int lockCourse(Connection connection, String courseId) throws SQLException {
        try (var lock = connection.prepareStatement(
                "SELECT capacity - occupied AS seats FROM demo7_course WHERE course_id = ? FOR UPDATE")) {
            lock.setString(1, courseId);
            try (var rows = lock.executeQuery()) {
                if (!rows.next()) throw new SQLException("课程编号无效");
                return rows.getInt("seats");
            }
        }
    }

    private int count(Connection connection, String courseId) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT COUNT(*) FROM demo7_selection WHERE course_id = ?")) {
            statement.setString(1, courseId);
            try (var rows = statement.executeQuery()) { rows.next(); return rows.getInt(1); }
        }
    }
}
