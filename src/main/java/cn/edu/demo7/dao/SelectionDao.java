package cn.edu.demo7.dao;

import java.util.Map;

/** 正式选课的持久化接口；访客 Cookie 和登录 Session 不属于 DAO 的职责。 */
public interface SelectionDao {
    enum SelectionResult { ADDED, ALREADY_SELECTED, FULL, CLOSED }
    record Selection(SelectionResult result, Long id) {}
    /** 学号 → 课程号 → 选课记录 ID。 */
    Map<String, Map<String, Long>> findAll();
    int countByCourse(String courseId);
    /** 原子地检查重复、容量和截止时间，再写入记录。 */
    Selection select(String studentId, String courseId);
    /** 只删除当前学生的记录，返回是否确实退掉一门课。 */
    boolean drop(String studentId, long selectionId);
}
