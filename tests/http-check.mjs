import assert from 'node:assert/strict';

const base = process.env.DEMO7_BASE_URL ?? 'http://127.0.0.1:18091/demo7/';
let checks = 0;
function client() {
  const cookies = new Map();
  return async (path, method = 'GET', data) => {
    const response = await fetch(new URL(path, base), {
      method, signal: AbortSignal.timeout(10000),
      headers: { Cookie: [...cookies].map(([k, v]) => `${k}=${v}`).join('; ') },
      ...(data ? { body: new URLSearchParams(data) } : {})
    });
    for (const cookie of response.headers.getSetCookie()) {
      const first = cookie.split(';')[0], split = first.indexOf('=');
      const key = first.slice(0, split), value = first.slice(split + 1);
      if (/max-age=0/i.test(cookie)) cookies.delete(key); else cookies.set(key, value);
    }
    assert.match(response.headers.get('content-type'), /application\/json.*UTF-8/i);
    return { status: response.status, body: await response.json() };
  };
}
function check(result, status, expected) {
  assert.equal(result.status, status, JSON.stringify(result));
  if (expected) assert.equal(result.body.message, expected);
  checks++;
}
function verify(condition, message) { assert.ok(condition, message); checks++; }
const login = (user, id = '20260001') => user('api/sessions', 'POST', { studentId: id, password: 'demo123' });
let formalDropId;
const post = (user, operation, id, guest = false) => {
  const collection = guest ? 'api/draft-selections' : 'api/selections';
  if (operation === 'drop') return user(collection + '/' + (guest ? id : formalDropId), 'DELETE');
  return user(collection, 'POST', operation === 'select' ? {courseId:id} : {action:operation,courseId:id});
};
const a = client(), b = client(), guest = client();
check(await a('api/sessions/current'), 401, '请先登录');
check(await a('api/courses'), 401, '请先登录');
check(await post(a, 'select', 'CS101'), 401);
check(await a('api/sessions', 'POST', { studentId: '20260001', password: 'wrong' }), 401);
check(await guest('api/courses?guest=1'), 200);
check(await post(guest, 'select', 'CS101', true), 201, '已暂选，登录后确认');
const draft = (await guest('api/courses?guest=1')).body;
verify(draft.selectedCount === 1 && draft.credits === 3, '暂选计数和学分不变');
verify(draft.courses.find(c => c.id === 'CS101').remaining === 3, '访客暂选不占正式名额');
check(await post(guest, 'select', 'CS105', true), 409, '课程名额已满');
check(await post(guest, 'drop', 'CS101', true), 200, '已取消暂选');
check(await post(guest, 'select', 'CS101', true), 201);
const merged = await login(guest);
check(merged, 201, '登录成功');
verify(merged.body.mergeMessage.includes('已确认 Java 程序设计'), '登录时合并访客暂选');
verify((await guest('api/courses?guest=1')).body.selectedCount === 0, '登录后清除已处理暂选 Cookie');
const selected = (await guest('api/courses')).body;
verify(selected.selectedCount === 1 && selected.credits === 3, '数据库恢复正式选课和统计');
check(await login(a), 201);
const replaced = await guest('api/sessions/current');
check(replaced, 401);
verify(replaced.body.code === 'SESSION_REPLACED', '原有顶号业务码不变');
verify((await a('api/courses')).body.courses.find(c => c.id === 'CS101').selected, '换会话仍有原选课');
check(await post(a, 'select', 'CS101'), 409, '请勿重复选课');
check(await login(b, '20260002'), 201);
verify(!(await b('api/courses')).body.courses.find(c => c.id === 'CS101').selected, '学生选课隔离');
const english = await a('api/courses?keyword=java');
verify(english.body.courses.length === 1 && english.body.courses[0].id === 'CS101', 'GET 英文搜索');
verify((await a('api/courses?keyword=' + encodeURIComponent('陈老师'))).body.courses.length === 1, 'GET 中文搜索');
verify((await a('api/courses?keyword=unknown')).body.courses.length === 0, '空结果');
check(await post(a, 'select', 'CS105'), 409, '课程名额已满');
check(await post(a, 'select', 'UNKNOWN'), 404, '课程编号无效');
check(await post(a, 'invalid', 'CS101'), 400);
const race = await Promise.all([post(a, 'select', 'CS104'), post(b, 'select', 'CS104')]);
verify(race.map(r => r.status).sort().join(',') === '201,409', 'HTTP 竞争最后一个名额');
verify((await a('api/courses?keyword=CS104')).body.courses[0].remaining === 0, '名额没有超额');
const waiting = a('api/sessions/current?wait=1');
await new Promise(resolve => setTimeout(resolve, 150));
const newSession = client();
check(await login(newSession), 201);
const notification = await waiting;
check(notification, 401);
verify(notification.body.code === 'SESSION_REPLACED', '原异步长轮询仍即时通知顶号');
formalDropId = (await newSession('api/selections/CS101')).body.selectionId;
check(await post(newSession, 'drop', 'CS101'), 200, '退课成功');
check(await post(newSession, 'drop', 'CS101'), 404, '选课记录不存在');
check(await newSession('api/sessions/current', 'DELETE'), 200, '已退出登录');
check(await newSession('api/courses'), 401);
// 在测试库中留下 CS102，用于后续重启整个 Tomcat 的持久化核对。
check(await login(newSession), 201);
check(await post(newSession, 'select', 'CS102'), 201);
console.log(`PASS HTTP: ${checks} checks (resource GET/POST/DELETE, guest merge, session replacement, long polling, concurrency).`);
