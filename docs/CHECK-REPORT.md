# demo7 PostgreSQL + DAO 自检报告

检查日期：2026-11-25（Asia/Shanghai）。最终检查直接在原项目 `D:\JAVA\IntelliJ IDEA 2025.2.2\demo7` 中运行，不只是对临时工作副本检查。

## 结论

**Maven clean package 构建成功，87 项实际运行检查全部通过。**

| 检查组 | 通过数 | 验证内容 |
| --- | ---: | --- |
| DAO / PostgreSQL | 38 | 原课程数据、参数化查询、插入/删除、重复与满员、外键异常回滚、数据库约束、五轮独立 DAO 并发抢最后一席 |
| 跨 JVM 持久化 | 1 | 写入进程退出后，新 Java 进程仍能读到记录；重复初始化没有覆盖选课 |
| 真实 HTTP 回归 | 39 | GET 查询、POST 选退课、401/400/409、中文搜索、学生隔离、访客暂选和登录合并、Cookie 清除、顶号与异步长轮询、并发容量 |
| Tomcat 重启 | 3 | 停止检查 Tomcat，再启动同一 WAR，重新登录仍读到先前正式选课 |
| 数据库故障 | 6 | 故障时返回 503 JSON、不泄露连接地址、登录合并失败保留暂选 Cookie |
| **总计** | **87** | 全部通过 |

## 运行环境和隔离

- JDK 21，Tomcat 11.0.27，PostgreSQL 18.7，pgJDBC 42.7.14。
- 应用仍是两个 Servlet、两个静态 HTML 页面。
- WAR 的 `WEB-INF/lib` 只有 `postgresql-42.7.14.jar`。Servlet API 由 Tomcat 提供；没有 Spring、MyBatis、Hibernate、JUnit 或连接池框架。
- 测试连接 `demo7_check`，不清理正式库 `demo7`。测试 Tomcat 监听 `127.0.0.1:18091`，完成后已停止，测试记录已清理。
- 正式库已建好三张表，初始为两个原模拟学生、五门原课程，未写入测试选课。
- PostgreSQL 使用本机独立数据目录和 `127.0.0.1:55432`，未安装系统服务，保持运行供原 IDEA 项目使用。

## 原有逻辑核对

相对改动前备份，以下九个文件通过哈希比较，内容完全一致：

`LoginSession.java`、`GuestCourses.java`、`web.xml`、`index.html`、`courses.html`、`common.js`、`login.js`、`courses.js`、`style.css`。

Servlet 中仅替换存储访问，并增加数据库异常的 JSON 响应处理。仍保留原来的认证、Cookie 暂选、逐门合并、单账号单会话、异步通知、选退课结果、初始名额和 JSON 成功结构。

正式选课不再在应用重启后清空，这是本次 PostgreSQL 持久化要求带来的预期变化。

## 重复执行

在原 demo7 根目录执行：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\check.ps1
```

检查原始输出：`.runtime/check-report.txt`。该脚本包含实际 DAO 和 HTTP 检查，不能仅用 Maven 的 BUILD SUCCESS 替代它。

原项目备份：`D:\download\codex-data\backups\demo7-before-postgresql-20261125-161407`。
