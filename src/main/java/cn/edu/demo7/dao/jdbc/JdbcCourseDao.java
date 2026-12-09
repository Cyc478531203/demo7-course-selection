package cn.edu.demo7.dao.jdbc;

import cn.edu.demo7.dao.CourseDao;
import cn.edu.demo7.db.Database;
import cn.edu.demo7.model.Course;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** DAO 实现：只负责课程表的 SQL 查询和结果映射。 */
public final class JdbcCourseDao implements CourseDao {
    @Override
    public List<Course> findAll() {
        try (var connection = Database.connect();
             var statement = connection.prepareStatement("SELECT * FROM demo7_course ORDER BY course_id");
             var rows = statement.executeQuery()) {
            List<Course> courses = new ArrayList<>();
            while (rows.next()) courses.add(map(rows));
            return courses;
        } catch (SQLException error) { throw Database.failure(error); }
    }

    @Override
    public Course findById(String courseId) {
        try (var connection = Database.connect();
             var statement = connection.prepareStatement("SELECT * FROM demo7_course WHERE course_id = ?")) {
            statement.setString(1, courseId);
            try (var rows = statement.executeQuery()) { return rows.next() ? map(rows) : null; }
        } catch (SQLException error) { throw Database.failure(error); }
    }

    private Course map(ResultSet row) throws SQLException {
        return new Course(row.getString("course_id"), row.getString("name"), row.getString("teacher"),
                row.getInt("credits"), row.getString("class_time"), row.getInt("capacity"), row.getInt("occupied"));
    }
}
