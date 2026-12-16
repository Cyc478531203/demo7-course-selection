import assert from 'node:assert/strict';

// This instance runs against demo7_check with a deadline already in the past.
const base = process.env.DEMO7_BASE_URL ?? 'http://127.0.0.1:18091/demo7/';
const login = await fetch(base + 'api/sessions?marker=audit-query-marker', {
  method: 'POST',
  headers: {Cookie: 'DEMO7_DRAFT_CS101=1'},
  body: new URLSearchParams({studentId: '20260001', password: 'demo123'})
});
assert.equal(login.status, 201);
assert.match((await login.json()).mergeMessage, /选课已截止/);
const cookie = login.headers.getSetCookie().map(value => value.split(';')[0]).join('; ');
const request = (path, method = 'GET', body) => fetch(base + path, {
  method, headers: {Cookie: cookie}, ...(body ? {body: new URLSearchParams(body)} : {})
});
for (const [path, method, body] of [
  ['api/selections', 'POST', {courseId: 'CS101'}],
  ['api/selections/CS101', 'PUT'],
  ['api/draft-selections', 'POST', {courseId: 'CS101'}],
  ['api/draft-selections/CS101', 'PUT']
]) {
  const response = path.startsWith('api/draft-selections')
    ? await fetch(base + path, {method, ...(body ? {body: new URLSearchParams(body)} : {})})
    : await request(path, method, body);
  assert.equal(response.status, 409);
  assert.equal((await response.json()).code, 'SELECTION_CLOSED');
}
const catalog = await (await request('api/courses')).json();
assert.equal(catalog.selectionOpen, false);
assert.equal(catalog.courses.find(course => course.id === 'CS101').selected, false);
const selected = catalog.courses.find(course => course.id === 'CS102');
assert.match(selected.selectionId, /^\d+$/);
const member = 'api/selections/' + selected.selectionId;
assert.equal((await request(member, 'DELETE')).status, 200);
assert.equal((await request(member)).status, 404);
const after = await (await request('api/courses/CS102')).json();
assert.equal(after.remaining, selected.remaining + 1);
console.log('PASS: closed window rejects all additions and login merge; reading and DELETE by ID still work.');
