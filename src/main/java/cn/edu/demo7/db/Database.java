package cn.edu.demo7.db;

import cn.edu.demo7.dao.DataAccessException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/** 原生 JDBC 连接工厂：集中读取外部配置、加载驱动和初始化表，不引入连接池或框架。 */
public final class Database {
    private static volatile boolean initialized;
    private Database() {}

    public static Connection connect() throws SQLException {
        initialize();
        return open();
    }

    /** 每个应用实例只初始化一次；事务锁保证多个实例同时启动时不会重复建表或覆盖数据。 */
    private static synchronized void initialize() throws SQLException {
        if (initialized) return;
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try (var lock = connection.prepareStatement("SELECT pg_advisory_xact_lock(20261125, 0)")) {
                lock.execute();
                try (InputStream stream = Database.class.getResourceAsStream("/db/schema.sql")) {
                    if (stream == null) throw new IOException("db/schema.sql not found");
                    String sql = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
                    for (String statement : sql.split(";")) {
                        if (!statement.isBlank()) {
                            try (var command = connection.createStatement()) { command.execute(statement); }
                        }
                    }
                }
                connection.commit();
                initialized = true;
            } catch (SQLException | IOException error) {
                connection.rollback();
                throw new SQLException("数据库初始化失败", error);
            }
        }
    }

    private static Connection open() throws SQLException {
        try {
            // Tomcat 的 Web 应用类加载器独立，显式加载驱动可避免首次发现 JDBC 驱动的差异。
            Class.forName("org.postgresql.Driver");
            Properties config = new Properties();
            try (InputStream defaults = Database.class.getResourceAsStream("/database.properties")) {
                if (defaults != null) config.load(defaults);
            }
            String file = setting("config", config);
            if (!file.isBlank()) {
                try (InputStream external = Files.newInputStream(Path.of(file))) { config.load(external); }
            }
            Properties credentials = new Properties();
            credentials.setProperty("user", setting("user", config));
            credentials.setProperty("password", setting("password", config));
            credentials.setProperty("connectTimeout", "5");
            credentials.setProperty("socketTimeout", "15");
            credentials.setProperty("ApplicationName", "demo7-course-selection");
            return DriverManager.getConnection(setting("url", config), credentials);
        } catch (IOException | ClassNotFoundException error) {
            throw new SQLException("请检查 PostgreSQL 驱动和外部数据库配置", error);
        }
    }

    /** 优先级：JVM 参数 > 环境变量 > 外部配置 > 打包的默认值。密码不写进 Java 或 WAR。 */
    private static String setting(String key, Properties config) {
        String value = System.getProperty("demo7.db." + key);
        if (value == null) value = System.getenv("DEMO7_DB_" + key.toUpperCase(java.util.Locale.ROOT));
        return value == null ? config.getProperty("db." + key, "") : value;
    }

    public static DataAccessException failure(SQLException error) {
        return new DataAccessException("数据库暂时不可用，请稍后重试", error);
    }
}
