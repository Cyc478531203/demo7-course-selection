# REST API 改造验收

日期：2026-12-09。对象：原 demo7 Servlet + PostgreSQL + DAO 系统，版本 `1.1.0-SNAPSHOT`。实验一为另一独立项目，不纳入本次 API 改造。

## 原版检查与版本顺序

原接口使用 `POST /api/courses` 携带 `action=select/drop`，退出为 `POST /api/login + action=logout`，属于动作式接口。本次先恢复并逐文件核对备份，将原版提交至 main，创建并上传 `v1.0.0-servlet-baseline` 标签；确认上传成功后才创建 `feature/restful-selection-api` 分支修改接口。原版提交为 `f2faf7d03f9ed6045f9fd0d19fa536707385684b`。

## HTTP 和数据库检查

通过 `scripts/check.ps1` 使用 JDK 21、Tomcat 11.0.27、Servlet 6.1 和真实 PostgreSQL 执行。测试仅连接 `demo7_check`，并在结束清理测试选课记录，未清理或修改正式 demo7 库的选课数据。

| 检查 | 结果 |
| --- | --- |
| Maven 干净构建 | 成功生成 demo7.war；应用依赖仅 Servlet API 与 PostgreSQL 驱动 |
| 原 JDBC DAO 约束、事务和并发 | 38 项通过，原 SQL、行锁和判断顺序保持原样 |
| 跨 JVM 持久化 | 1 项通过 |
| 原业务 HTTP 流程迁移回归 | 39 项通过，含访客合并、顶号、异步长轮询和容量竞争 |
| REST 资源边界和四方法 | 79 项通过 |
| 整个 Tomcat 重启后仍有正式选课 | 3 项通过 |
| 数据库故障 | 6 项通过，503 JSON，不暴露连接详情，保留访客暂选 |

合计 166 项 HTTP / 数据库检查通过。PUT 首次创建返回 201 和 Location，重复 PUT 返回 200 且不重复占名额；POST 重复新增返回 409；DELETE 后再次 DELETE 返回 404，但保持同样的已删除状态。正式选课只依赖当前会话，不能通过 studentId 或 guest 参数访问他人选课。集合与成员的方法不匹配返回 405，OPTIONS 的 Allow 与资源操作对应。

## 实际 Edge 浏览器检查

另完成 8 组实际网页流程：错误登录、访客五门课程浏览和 PUT 暂选、刷新与中文搜索、POST 登录后合并暂选、正式 PUT 选课与 DELETE 退课统计、重复 PUT、同账号即时顶号及退出，以及捕获 GET/POST/PUT/DELETE 四种实际浏览器请求。未发现未捕获的 JavaScript 异常。浏览器测试使用现有本机测试工具，未添加应用运行依赖。

## 分离与一致性检查

- 原 demo7 路径恢复为旧 Servlet 系统，并在功能分支提供本次 REST 改造；完整原版保留于 main 和基线标签。
- 实验一完整迁入独立 `web开发实验一` 文件夹，原 course-system-lab1 Git 历史保持；用 JDK 17 重新构建成功，四个 ZIP 内容与源文件逐字节一致。
- demo7 与实验一使用不同 Git 仓库、Maven 坐标、Servlet 版本和数据库，避免混用。IDEA 本机运行配置分别使用 Tomcat11/8081 与 Tomcat10.1.62/8082。
- 对改造代码的 DAO、Database、Model、数据库资源与原版逐字节比较；未引入 Spring、ORM、JSON 库或连接池。
- 提交前扫描实际 Git 暂存文件，排除数据库密码、API Token、本机配置、target、.runtime 和 IDE 元数据。

此分支通过 PR 提交，不自动合并；今后的原系统变更继续使用功能分支与 PR。
