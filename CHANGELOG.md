# 版本记录

## 1.1.0-SNAPSHOT · REST API 改造（PR）

- 正式退课通过 `DELETE /api/selections/{selectionId}` 按记录 ID 删除本人选课，已有记录自动补 ID。
- 新增选课截止时间，北京时间 2026-12-16 16:00，覆盖正式选课、访客暂选及登录合并。退课在截止后仍可执行。
- 通过原生 Servlet Filter 记录操作结果，包括异步请求和失败状态。

- 使用课程、正式选课、访客暂选、登录会话四类资源；实现 GET、POST、PUT、DELETE。
- 正式选课和访客暂选支持 POST 新增、PUT 幂等确认、DELETE 取消；新增资源返回 201 与 Location。
- 登录改为 POST sessions，退出改为 DELETE sessions/current；保留原会话鉴权和顶号长轮询。
- 同步前端、课堂 DevTools 示例、原 HTTP 回归和 REST 专项检查。
- 保留原 DAO、SQL、表结构、正式库选课数据和业务规则，不引入框架。

## v1.0.0-servlet-baseline · 原版基线

2026-12-09 从改 Spring MVC 前的备份恢复并首先上传。原 Servlet、PostgreSQL 和 DAO 实现原样保留；main 及标签可用于查看、构建或回退。后续版本通过 PR 审阅后再合并。
