package cn.edu.demo7.dao;

import java.util.Map;
import java.util.Set;

/** 正式选课的持久化接口；访客 Cookie 和登录 Session 不属于 DAO 的职责。 */
public interface SelectionDao {
    enum SelectionResult { ADDED, ALREADY_SELECTED, FULL }
    Map<String, Set<String>> findAll();
    int countByCourse(String courseId);
    /** 原子地检查重复和容量并插入，保持原有的三种选课结果。 */
    SelectionResult select(String studentId, String courseId);
    /** 只删除当前学生的记录，返回是否确实退掉一门课。 */
    boolean drop(String studentId, String courseId);
}
