package cn.edu.demo7.model;

/** 课程数据对象：只承载数据，不处理 HTTP，也不执行 SQL。字段与原课程模型一致。 */
public record Course(String id, String name, String teacher, int credits,
                     String time, int capacity, int occupied) {}
