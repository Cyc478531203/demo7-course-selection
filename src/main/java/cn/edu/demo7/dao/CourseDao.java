package cn.edu.demo7.dao;

import cn.edu.demo7.model.Course;
import java.util.List;

/** DAO 接口：Servlet 只依赖课程查询能力，不关心 JDBC、连接和 SQL 的细节。 */
public interface CourseDao {
    List<Course> findAll();
    Course findById(String courseId);
}
