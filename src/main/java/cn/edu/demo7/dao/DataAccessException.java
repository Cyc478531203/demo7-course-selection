package cn.edu.demo7.dao;

/** 将 JDBC 异常封装到数据访问层；Servlet 统一记录原因并返回 JSON，避免泄露连接信息。 */
public class DataAccessException extends RuntimeException {
    public DataAccessException(String message, Throwable cause) { super(message, cause); }
}
