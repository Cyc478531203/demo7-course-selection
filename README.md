# demo7 · 原生 Servlet 选课系统

这是原有 Servlet + PostgreSQL + DAO 选课系统的独立项目。保留两个 Servlet、两个静态页面、`cn.edu.demo7` 包名、五门课程、访客暂选、登录合并、正式选退课、搜索、学分统计和单账号单会话规则。没有 Spring、ORM、第三方 JSON 库或连接池。

实验一已分离到同级的 **web开发实验一** 文件夹，使用独立仓库 `course-system-lab1`；本仓库 `demo7-course-selection` 仅管理原选课系统及其后续改动。

## 版本管理

- `main` / `v1.0.0-servlet-baseline`：从改 Spring MVC 前的备份原样恢复的 Servlet + PostgreSQL + DAO 版本，先独立提交并上传。
- `feature/restful-selection-api`：`1.1.0-SNAPSHOT`，将动作式接口改为资源化 REST 风格接口，通过 PR 提交；合并前 main 保持原版。
- 后续改动从主分支建立功能分支，运行自检、提交代码、推送分支并创建 PR；不直接覆盖原版提交，不强制推送或重写历史。

本次 API 是有意的接口升级：旧版 `POST api/courses + action=select/drop` 与 `api/login` 不再作为运行接口。DAO 的 SQL、事务、课程行锁、表结构及正式库数据保持不变；旧接口可在原版标签查看和运行。

## 环境和运行

JDK 21、Maven 3.9.x、Tomcat 11.0.27 / Jakarta Servlet 6.1、独立 PostgreSQL。`pom.xml` 仅声明 Servlet API（provided）和 `org.postgresql:postgresql:42.7.14`。WAR 中只有 PostgreSQL 驱动，无框架。

本机先执行 `scripts/start-db.ps1` 启动 PostgreSQL，再执行 `mvn clean package` 生成 `target/demo7.war`。默认数据库为 `demo7`，端口 55432；真实密码只保存在项目外部，不进入源码或 WAR。安装、建库、配置及异机运行方法见 [PostgreSQL 与 DAO 说明](docs/POSTGRESQL-DAO.md)。可用 `DEMO7_DB_URL`、`DEMO7_DB_USER`、`DEMO7_DB_PASSWORD` 或 `-Ddemo7.db.*` 覆盖配置。

IDEA 中打开本项目并重新加载 Maven，SDK 和 Maven Runner 使用 JDK 21，运行 **demo7 - Course Selection**（Tomcat 11）。本机沿用端口 8081、上下文 `/demo7_war_exploded`，访问 `http://localhost:8081/demo7_war_exploded/`。标准 WAR 部署时上下文为 `/demo7`，例如 `http://localhost:8080/demo7/`。前端使用相对地址，两种上下文均可运行。

虚构演示账号：`20260001` / `20260002`，密码均为 `demo123`，姓名为张同学、李同学。两学生演示请使用不同浏览器会话。

## REST API

API 路径相对于应用上下文；返回 UTF-8 JSON 和 `Cache-Control: no-store`，沿用 Cookie/Session 登录。资源分为课程、正式选课、访客暂选和当前登录会话。

| 方法 | 路径 | 含义 |
| --- | --- | --- |
| POST | `api/sessions` | 登录，创建会话；表单为 studentId、password |
| GET | `api/sessions/current` | 查询当前学生 |
| GET | `api/sessions/current?wait=1` | 原异步长轮询，等待顶号或超时 |
| DELETE | `api/sessions/current` | 退出，重复退出不产生额外状态变化 |
| GET | `api/courses?keyword=Java` | 查询课程列表；保留原五门课程与统计 |
| GET | `api/courses/{courseId}` | 查询一门课程 |
| GET | `api/selections` | 当前学生的正式选课列表 |
| GET | `api/selections/{selectionId}` | 按选课记录 ID 查询自己的选课记录 |
| POST | `api/selections` | 表单 courseId，新建正式选课；重复提交返回 409 |
| PUT | `api/selections/{courseId}` | 幂等地确保已选；无请求体，已选时保持不变 |
| DELETE | `api/selections/{selectionId}` | 删除自己的选课记录，释放名额；记录不存在或不属于当前学生时返回 404 |
| GET/POST | `api/draft-selections` | 查看暂选列表 / 通过表单 courseId 新增暂选 |
| GET/PUT/DELETE | `api/draft-selections/{courseId}` | 查看 / 幂等暂选 / 取消暂选 |

`GET api/courses?guest=1` 继续提供原访客课程浏览；正式选课资源始终要求会话认证，不能用 guest、studentId 等查询参数冒充学生。资源 OPTIONS 返回适当的 Allow；集合和成员的 HTTP 方法不匹配时返回 405。

POST、PUT 创建正式选课后返回 **201** 和带 `selectionId` 的 **Location**。`selectionId` 是 PostgreSQL 生成的数字 ID，JSON 以字符串传输，以保留 BIGINT 精度。已有记录自动补 ID，原学号与课程号联合主键仍用于防重复。正式选课列表和课程列表也会在本人已选的项目上返回 `selectionId`。PUT 按课程号确认，截止前重复确认返回 200。DELETE 按选课记录 ID 和当前学号删除，重复退课或删除他人记录均返回 404。访客暂选继续按课程号处理。

## 截止时间和操作日志

默认截止时间为 **2026-12-16 16:00（北京时间）**。到达截止时间后，正式与访客选课 POST/PUT 返回 `409 / SELECTION_CLOSED`，登录时的暂选合并也停止增加正式记录。查询、退课、取消暂选和登录照常。服务端在业务入口检查，JDBC 在取得课程锁后写入前用数据库实时时钟再次检查。测试实例可用 `-Ddemo7.selection.deadline=<带时区的 ISO 时间>` 验证截止前后，应用默认值固定，不随重启或跨天改变。

`OperationLogFilter` 记录每个进入应用的 HTTP 请求，包括成功、失败以及异步长轮询完成时的状态。日志包含时间、已识别的学号、方法、资源路径、状态码和耗时，写入 Tomcat 应用日志（通常是 `CATALINA_BASE/logs/catalina.*.log` 或 IDEA 的运行日志）。日志省略请求体、查询串、密码、Cookie 和 Session ID。Filter 只负责记录，选课规则由 Servlet 和 DAO 执行。

方法语义参考 [RFC 9110](https://www.rfc-editor.org/rfc/rfc9110.html#name-method-definitions)。`UPDATE` 是常见数据库动作名，本系统实际使用标准 HTTP 的 GET、POST、PUT、DELETE。

## 保留的业务规则

正式选课通过原 JDBC DAO 写入 PostgreSQL，退出或重启后记录仍保留。联合主键防重复，事务和课程行锁保证不会超额选课。CS104 只有一个初始空位，CS105 初始满员；不是实验一的四门统一课程。

访客暂选仍保存在七天有效的 HttpOnly Cookie 中，按课程独立更新，不占用正式名额。登录时校验密码并建立会话，再按原规则合并暂选：有名额的确认、原本已选的保留一份、满员或无效的跳过并提示；数据库故障时保留暂选以便重试。

同一学号只保留最近登录的会话，原会话通过 Servlet 异步长轮询立即收到 `401 / SESSION_REPLACED` 并回登录页。长轮询不续期，30 分钟空闲时间依据上一次普通鉴权请求计算。同一浏览器的普通标签页共享 Cookie，演示顶号需要无痕窗口或其他浏览器。

## 课堂 DevTools 演示

打开 F12 → Network → Fetch/XHR，勾选 Preserve log：

1. 登录：观察 `POST api/sessions` 的 Form Data、201、Location 和响应 JSON。
2. 查询：观察 `GET api/courses?keyword=Java` 的查询参数和课程 JSON。
3. 点击选课：观察 `PUT api/selections/CS101`，首次 201，重复 PUT 200，不会重复占名额。
4. 点击退课：观察 `DELETE api/selections/{selectionId}`，该 ID 来自课程接口响应。退出则为 `DELETE api/sessions/current`。

也可在当前页面控制台调用 `fetch('api/selections', {method:'POST', body:new URLSearchParams({courseId:'CS101'})})`，观察“集合 POST 创建”与“成员 PUT 幂等确认”的区别。查看请求和响应时不要发布密码、Cookie 或真实数据库凭证截图。

## 自检

运行 `scripts/check.ps1`：在独立 `demo7_check` 库检查 DAO 事务、REST、重启持久化、截止时间、数据库故障及 Filter 日志。已启动 PostgreSQL 时可设置 `DEMO7_DB_CONFIG` 为外部配置文件路径，并加 `-SkipDatabaseStart`。Node.js 仅用于测试。

本次结果见 [REST API 自检记录](docs/REST-CHECKS.md)。[旧自检记录](docs/CHECK-REPORT.md)保留为历史资料；已恢复原版可通过 Git 标签查阅。
