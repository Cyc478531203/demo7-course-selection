# demo7：原生 JDBC + DAO 改动说明

本次在原有 `D:\JAVA\IntelliJ IDEA 2025.2.2\demo7` 基础上改进，不替换为新项目，不引入 Spring、MyBatis、Hibernate、连接池或其他业务框架。Maven 新增的唯一运行依赖是 PostgreSQL JDBC 驱动 `org.postgresql:postgresql:42.7.14`。

## 原有行为与本次变化

保留原来的两个 Servlet、两个 HTML、接口路径、GET/POST 参数、JSON 成功结构、400/401/409 业务提示、课程初始数据、名额计算、重复选课规则、退课、搜索和学分统计。

`LoginSession.java`、`GuestCourses.java`、所有 HTML/CSS/JavaScript 和 `web.xml` 均未改动。访客暂选仍使用原 Cookie，不占正式名额；登录后仍逐门合并，原本已选、已满和无效课程的处理方式不变；原有顶号长轮询与会话规则保留。

**唯一有意改变的存储行为**：正式选课从静态内存 Map 改为 PostgreSQL。退出、Tomcat 重启或应用重新部署后，正式记录不再丢失。数据库不可用时返回 HTTP 503 / `DATABASE_UNAVAILABLE`，不退回临时内存存储；登录合并失败时保留暂选 Cookie，避免丢失意向。

此前版本的内存记录不能在旧应用已经停止后自动恢复。本次不伪造历史记录、不把测试数据写入正式库；新发生的正式选课和登录确认会写入数据库。

## DAO 设计模式及代码注释

```text
浏览器 → 原 Servlet（HTTP、Session/Cookie、业务响应）
                  ↓ 依赖接口
           CourseDao / SelectionDao
                  ↓ 接口实现
        JdbcCourseDao / JdbcSelectionDao
                  ↓ 标准 JDBC
           Database 连接工厂 → PostgreSQL
```

| 文件 | 职责及说明 |
| --- | --- |
| `model/Course.java` | 原课程 record 的数据对象，字段不变，不执行 SQL |
| `dao/CourseDao.java` | 课程数据访问接口：列表和按编号查询 |
| `dao/SelectionDao.java` | 正式选课数据访问接口：查询、计数、原子选课、退课 |
| `dao/jdbc/JdbcCourseDao.java` | 用 PreparedStatement 查询并映射课程对象 |
| `dao/jdbc/JdbcSelectionDao.java` | 选课表增删查、事务提交/回滚、课程行锁 |
| `db/Database.java` | 驱动加载、外部配置、连接和幂等初始化 |
| `dao/DataAccessException.java` | 数据层异常，交由 Servlet 记录并转换为 JSON |

对应的 Javadoc、职责注释、事务及行锁注释已写入源码，接口实现使用 `@Override`。本项目不使用框架注解（如 `@Repository`、`@Transactional`），事务通过 JDBC 的 `setAutoCommit(false)`、`commit()`、`rollback()` 实现。

Servlet 不再持有正式选课 Map，也不出现 SQL。查询时 DAO 返回的 Map 只是数据库快照，不是另一份持久化状态。原 Servlet 的同步锁保留，DAO 另用数据库课程行锁保证不同 DAO/应用实例之间也不会超额。

## 表结构和事务

自动初始化脚本：`src/main/resources/db/schema.sql`。首次连接执行，后续启动只检查并补齐缺失的初始记录，不删除或覆盖现有选课。

| 表 | 内容 |
| --- | --- |
| `demo7_student` | 原来两个模拟学号和姓名，供选课外键校验；登录账号密码规则仍在原 Java 中 |
| `demo7_course` | 原有五门课程及其教师、时间、学分、容量和初始占用人数 |
| `demo7_selection` | `student_id`、`course_id`、`selected_at`：正式选课记录 |

选课表的联合主键禁止重复，外键禁止不存在的学生/课程，课程表 CHECK 约束保证初始占用人数合法，`course_id` 索引支持人数统计。表和关键列同时有 PostgreSQL `COMMENT` 注释。

正式选课：开启事务 → `SELECT ... FOR UPDATE` 锁定课程 → 检查重复 → 检查容量 → INSERT → 提交。异常时回滚。退课使用同一课程行锁，并通过 DELETE 影响行数判断是否确实退选。所有外部参数通过 PreparedStatement 绑定。

访客合并保持原来的“逐门确认、允许部分成功”语义，不变成整批全部成功或全部失败。

## 本机独立数据库

- PostgreSQL 18.7，免安装程序位于 `D:\download\codex-data\.tools\postgresql\pgsql`。
- 监听 `127.0.0.1:55432`，未安装 Windows 服务，没有修改其他数据库或全局 Tomcat。
- 正式演示库：`demo7`，应用账号：`demo7_app`。
- 隔离检查库：`demo7_check`，只由自检程序使用和清理。
- 数据文件：`D:\download\codex-data\demo7-postgresql-config\data`。
- 连接配置和随机生成的密码：`D:\download\codex-data\demo7-postgresql-config\database.properties`，不进入 Java 源码或 WAR。

数据库当前已初始化。日常启动：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\start-db.ps1
```

然后在 IDEA 的原 demo7 项目中 Reload Maven Changes，停止旧实例，再运行原 Tomcat 11 配置。访问 `http://127.0.0.1:8081/demo7_war_exploded/`，演示账号密码不变。数据库关闭后才需要重新执行启动脚本，不需要每次重复初始化。

停止独立数据库：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\stop-db.ps1
```

不要删除 `data` 目录来“重置”应用。可通过 psql 或数据库客户端查看正式记录：

```sql
SELECT s.student_id, s.name AS student_name,
       c.course_id, c.name AS course_name, e.selected_at
FROM demo7_selection e
JOIN demo7_student s ON s.student_id = e.student_id
JOIN demo7_course c ON c.course_id = e.course_id
ORDER BY e.selected_at;
```

换电脑时修改 `src/main/resources/database.properties` 的外部配置路径，或用 JVM 参数 `-Ddemo7.db.config=...` / 环境变量 `DEMO7_DB_CONFIG` 指定文件。单项覆盖支持 `demo7.db.url/user/password` 和 `DEMO7_DB_URL/USER/PASSWORD`。优先级：JVM 参数 > 环境变量 > 外部文件 > 默认值。新库需由账号先创建空数据库，应用会自动建表和导入原始课程。

## 自检

需要 JDK 21、本机 Tomcat 11、Maven 和 Node.js 18+。Node 仅用于接口检查，不是应用运行依赖。

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\check.ps1
```

脚本构建 WAR，再用 Java main 直接执行 DAO 检查、用隔离 Tomcat 的 18091 端口执行真实 HTTP 检查，完成后停止检查 Tomcat 并清理 `demo7_check` 的测试记录。脚本不会停止端口被占用的其他进程，不连接或清理正式演示库的选课表。

本次结果见 `docs/CHECK-REPORT.md`。原始执行输出保存在 `.runtime/check-report.txt`。

参考：[PostgreSQL JDBC 连接说明](https://jdbc.postgresql.org/documentation/use/)、[PostgreSQL 行锁说明](https://www.postgresql.org/docs/18/explicit-locking.html)。
