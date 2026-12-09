# demo7 · 学生选课系统

这是在原有 IDEA J2EE / Maven Web 模板上接入的选课系统，保留项目名 `demo7`、Java 包名 `cn.edu.demo7` 和 WAR 项目结构。项目只有两个 Servlet、两个静态 HTML 页面，使用 PostgreSQL 和原生 JDBC 持久化正式选课，通过 DAO 分离数据访问，不使用第三方业务框架。

## PostgreSQL 与 DAO 更新

先运行 `scripts/start-db.ps1` 启动独立本地 PostgreSQL，再在 IDEA 中重新加载 Maven 并重启原 Tomcat 实例。正式库为 `demo7`，端口为 `55432`；随机密码位于项目外部配置中，不进入源码或 WAR。详细结构、SQL、配置和检查方法见 [PostgreSQL 与 DAO 说明](docs/POSTGRESQL-DAO.md)，检查结果见 [自检报告](docs/CHECK-REPORT.md)。

## 在已经打开的 IDEA 中运行

1. 如果 IDEA 提示 Maven 项目有变更，点击 **Load Maven Changes / 加载 Maven 更改**，或点击 Maven 工具窗口的 **Reload All Maven Projects**。
2. 右上角运行配置选择 **demo7 - Course Selection**，点击绿色运行按钮（Shift+F10）。也可以沿用原来的 **Tomcat 11.0.27** 配置，它的部署名称和 context 保持兼容。
3. 浏览器打开 **http://127.0.0.1:8081/demo7_war_exploded/**。
4. 学号 `20260001` / `20260002`，密码均为 `demo123`。
5. 停止或修改 Java 后重新启动，使用 IDEA 的停止和运行按钮。需要调试时在 Servlet 中设置断点，使用 Shift+F9。

运行配置使用本机已登记的 **Tomcat 11.0.27**，JDK 为本机 **21**；部署产物为 `demo7:war exploded`，Application context 为 `/demo7_war_exploded`，HTTP 端口为 `8081`。没有修改全局 Tomcat 配置。

## 代码讲解顺序

```text
src/main/java/cn/edu/demo7/
  LoginServlet.java     POST 登录/退出，GET 查询当前用户
  LoginSession.java     单账号单会话、顶号校验、会话清理
  CourseServlet.java    查询课程、暂选、正式选退课和登录合并
  GuestCourses.java     读取、设置和清除访客暂选 Cookie
src/main/webapp/
  index.html            静态登录页
  courses.html          静态选课页
  login.js              登录请求、传递合并提示与顶号提示
  courses.js            访客和登录模式、课程操作、合并提示与顶号通知
  common.js             fetch、JSON 响应处理与会话失效跳转
  style.css             共用样式
  WEB-INF/web.xml       两个 Servlet 的注册和 URL 映射
```

原模板的 `HelloServlet.java` 和 `index.jsp` 已备份并移出项目，避免多出第三个 Servlet 或 JSP 欢迎页。原先完整源码和 IDEA 配置已备份在 `D:\download\codex-data\backups` 中，以 `demo7-before-course-system-` 开头的目录下。

账号和密码校验保留在原 Java 中。原有五门课程由初始化 SQL 写入 PostgreSQL；正式选课经 DAO 写入数据库，退出、重启或重新部署应用后仍会保留。实现登录校验、中文搜索、两学生选课隔离、重复选课校验、名额检查、退课和学分统计。CS104 只有一个空位，CS105 初始已满。演示两个学生时请使用不同浏览器或普通/无痕窗口。

## 访客暂选与登录合并

1. 在登录页点击 **访客选课**。在原课程页搜索课程，点击 **暂选** 或 **取消暂选**。刷新后会恢复这个浏览器的暂选记录。
2. 点击 **登录并确认**，用同一个浏览器提交原来的登录表单。密码校验通过后自动合并，课程页显示本次已确认、原本已选和名额已满的课程。
3. 演示名额冲突时，在访客窗口先暂选 `CS104`，再用另一个浏览器登录 `20260002` 正式选中它。回到访客窗口用 `20260001` 登录，系统会提示这门课已满，其他有名额的课程仍可合并。

- **访客 Cookie**。访客请求使用 `api/courses?guest=1`。暂选时，Servlet 通过 `Set-Cookie` 为该课程保存一个值为 `1` 的 Cookie，例如 `DEMO7_DRAFT_CS101`。Cookie 默认保存七天，浏览器后续会随同应用内请求发回它。取消暂选时，Servlet 将对应 Cookie 的 `Max-Age` 设为 `0`。各课程独立保存，避免不同标签页暂选不同课程时覆盖彼此的记录。
- **登录后确认**。`LoginServlet` 先验证账号密码并建立登录会话，再读取请求中的暂选 Cookie。Cookie 中的课程编号只代表意向。服务端逐门校验课程编号、重复选课和剩余名额，保留正式选课与合并共用的锁，并经 DAO 的数据库事务写入正式选课表。暂选期间不占用名额。
- **合并结果**。处理完毕后，服务端清除本次处理的暂选 Cookie，并随登录 JSON 返回 `mergeMessage`。前端用 `sessionStorage` 把这条提示带到课程页。密码错误时暂选保留，已经正式选过的课程保留一份，名额已满的课程跳过并提示。

## 同一账号异地登录演示

1. 用普通窗口登录 `20260001`，选一门课并保持课程页打开。
2. 用无痕窗口或另一浏览器登录同一个账号。新会话可继续查看和操作该账号的选课记录。
3. 新登录生效后，旧窗口通过已建立的长轮询立即收到顶号结果，自动跳回登录页并显示“账号已在其他会话登录，请重新登录。”
4. 如果第二个窗口改用 `20260002`，两个账号可以同时使用。实体设备演示时，两台设备需要访问同一个可达的 Tomcat 实例。本项目的默认演示地址是本机回环地址。

两个普通标签页通常共享 `JSESSIONID`，请用独立浏览器会话演示。判定依据是同一学号的新会话，同 IP 的两个独立会话也能演示顶号。

## 实现原理

- **Servlet、Cookie 与 Session**。密码校验成功后，`LoginServlet` 建立新的 `HttpSession`。Tomcat 通过 `JSESSIONID` Cookie 识别浏览器的会话，`LoginSession` 对象绑定在服务端的 Session 中。
- **按学号登记登录**。`ConcurrentHashMap.compute` 将同一学号的登记切换到新会话，并将旧登录凭据标记为已替换。会话退出或超时时，`HttpSessionBindingListener` 按学号和凭据一起清理，旧会话的清理不会删除新登记。这张表保存在单个 Tomcat 应用实例内。
- **后端授权**。查询当前用户和正式选课操作都经过会话校验。旧凭据收到 HTTP `401` 和 JSON 业务码 `SESSION_REPLACED`，未登录或会话过期收到 `LOGIN_REQUIRED`。访客接口只读取公开课程信息和当前浏览器的暂选数据。
- **Servlet 异步长轮询**。课程页用原生 `fetch` 发出 `GET api/login?wait=1`。Servlet 通过 `startAsync()` 暂挂请求并释放处理线程。新登录一旦替换旧会话，后端立刻恢复旧窗口的等待请求，返回 `401` 和 `SESSION_REPLACED`，由 `common.js` 跳转并让 `login.js` 显示提示。一次等待最多持续 25 秒，会话正常时浏览器随即建立下一次等待。长轮询不续期，30 分钟空闲超时从上一次普通鉴权请求计算。

## DevTools 展示 GET 和 POST

登录前按 F12，进入 Network，勾选 Preserve log，选择 Fetch/XHR。

| 操作 | 方法及地址 | 参数位置 |
| --- | --- | --- |
| 登录 | POST `api/login` | Payload → Form Data：studentId、password |
| 查询课程 | GET `api/courses?keyword=Java` | Query String Parameters：keyword |
| 访客查询和暂选 | GET / POST `api/courses?guest=1` | GET 读取 Cookie，POST 使用 action 和 courseId 并返回 Set-Cookie |
| 选课 | POST `api/courses` | Form Data：action=select、courseId=CS101 |
| 退课 | POST `api/courses` | Form Data：action=drop、courseId=CS101 |
| 当前用户 | GET `api/login` | 通过 Cookie 传递会话 |
| 等待会话变化 | GET `api/login?wait=1` | 通过 Cookie 传递会话，顶号时立即响应 |
| 退出 | POST `api/login` | Form Data：action=logout |

Headers 可见请求方法和 HTTP 状态；Response / Preview 可见后端 JSON。GET 用 URL 参数，POST 使用表单请求体 `application/x-www-form-urlencoded`；浏览器用 JSESSIONID Cookie 保持登录。课程操作后自动发出一个 GET 更新表格，注意在 Network 中选中对应的 POST 请求查看。

正常操作返回 200，参数错误返回 400，未登录或密码错误返回 401，重复选课或名额不足返回 409。所有业务响应均为 UTF-8 JSON。

`pom.xml` 只包含 Tomcat 提供的标准 `jakarta.servlet-api`（provided）和 PostgreSQL JDBC 驱动。Maven 只负责构建；没有引入 Spring、MyBatis 或其他业务框架。
