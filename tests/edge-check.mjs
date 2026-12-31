import assert from 'node:assert/strict';
const base = process.env.DEMO7_BASE_URL ?? 'http://127.0.0.1:18091/demo7/';
const mode = process.argv[2];
if (mode === 'failure') {
  const response = await fetch(base + 'api/courses?guest=1');
  assert.equal(response.status, 503);
  const body = await response.json();
  assert.equal(body.code, 'DATABASE_UNAVAILABLE');
  assert.ok(!JSON.stringify(body).includes('jdbc:'));
  const login = await fetch(base + 'api/sessions', {
    method: 'POST', headers: { Cookie: 'DEMO7_DRAFT_CS101=1' },
    body: new URLSearchParams({ studentId: '20260001', password: 'demo123' })
  });
  assert.equal(login.status, 503);
  assert.equal((await login.json()).code, 'DATABASE_UNAVAILABLE');
  assert.ok(!login.headers.getSetCookie().some(v => v.startsWith('DEMO7_DRAFT_') && /max-age=0/i.test(v)));
  console.log('PASS failure: 6 checks (503 JSON, no connection details, guest draft retained).');
} else {
  const login = await fetch(base + 'api/sessions', {
    method: 'POST', body: new URLSearchParams({ studentId: '20260001', password: 'demo123' })
  });
  assert.equal(login.status, 201);
  const cookie = login.headers.getSetCookie().map(v => v.split(';')[0]).join('; ');
  const response = await fetch(base + 'api/courses', { headers: { Cookie: cookie } });
  assert.equal(response.status, 200);
  assert.equal((await response.json()).courses.find(c => c.id === 'CS102').selected, true);
  console.log('PASS Tomcat restart: 3 checks (formal selection survives application restart).');
}
