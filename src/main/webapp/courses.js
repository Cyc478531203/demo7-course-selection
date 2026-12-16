const keyword = document.querySelector('#keyword');
const list = document.querySelector('#course-list');
const guest = new URLSearchParams(location.search).get('guest') === '1';
let catalogRequest = 0;

async function loadCourses() {
  const version = ++catalogRequest;
  const query = new URLSearchParams({ keyword: keyword.value });
  if (guest) query.set('guest', '1');
  const data = await request('api/courses?' + query);
  if (version !== catalogRequest) return;
  const deadline = new Date(data.selectionDeadline).toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai', hour12: false });
  document.querySelector('#selection-window').textContent = data.selectionOpen
    ? `选课截止时间 ${deadline}（北京时间）`
    : `选课已截止（${deadline}，北京时间），仍可退课。`;
  document.querySelector('#selected-count').textContent = data.selectedCount + ' 门';
  document.querySelector('#credits').textContent = data.credits + ' 学分';
  list.replaceChildren();
  document.querySelector('#empty').hidden = data.courses.length > 0;
  for (const course of data.courses) {
    const row = document.createElement('tr');
    const title = row.insertCell();
    const name = document.createElement('strong');
    name.textContent = course.name;
    const code = document.createElement('small');
    code.textContent = course.id;
    title.append(name, code);
    for (const value of [course.teacher, course.credits, course.time,
      course.remaining + ' / ' + course.capacity]) {
      row.insertCell().textContent = value;
    }
    const button = document.createElement('button');
    const selectLabel = guest ? '暂选' : '选课';
    const dropLabel = guest ? '取消暂选' : '退课';
    button.textContent = course.selected ? dropLabel : !data.selectionOpen ? '已截止' : course.remaining > 0 ? selectLabel : '已满';
    button.className = course.selected ? 'secondary' : 'primary';
    button.disabled = !course.selected && (!data.selectionOpen || course.remaining <= 0);
    const canClick = !button.disabled;
    button.addEventListener('click', async () => {
      button.disabled = true;
      try {
        const collection = guest ? 'api/draft-selections' : 'api/selections';
        const resourceId = course.selected && !guest ? course.selectionId : course.id;
        const result = await request(collection + '/' + encodeURIComponent(resourceId),
          course.selected ? 'DELETE' : 'PUT');
        showMessage(result.message + '：' + course.name);
        await loadCourses();
      } catch (error) {
        showMessage(error.message, true);
      } finally {
        button.disabled = !canClick;
      }
    });
    row.insertCell().append(button);
    list.append(row);
  }
}

document.querySelector('#search-form').addEventListener('submit', event => {
  event.preventDefault();
  showMessage('');
  loadCourses().catch(error => showMessage(error.message, true));
});
document.querySelector('#refresh').addEventListener('click', () => {
  keyword.value = '';
  showMessage('');
  loadCourses().catch(error => showMessage(error.message, true));
});
document.querySelector('#logout').addEventListener('click', async () => {
  try {
    await request('api/sessions/current', 'DELETE');
    location.replace('index.html');
  } catch (error) {
    showMessage(error.message, true);
  }
});

async function watchSession() {
  while (true) {
    try {
      await request('api/sessions/current?wait=1');
    } catch (error) {
      if (error.status === 401) return;
      // 连接中断时短暂等待，再重新建立长轮询。
      await new Promise(resolve => setTimeout(resolve, 1000));
    }
  }
}

(async () => {
  try {
    if (guest) {
      document.querySelector('#student').textContent = '访客';
      document.querySelector('#course-home').href = 'courses.html?guest=1';
      document.querySelector('#guest-login').hidden = false;
      document.querySelector('#guest-note').hidden = false;
      document.querySelector('#selection-label').textContent = '我的暂选';
      document.querySelector('#credits-label').textContent = '暂选总学分';
    } else {
      const student = await request('api/sessions/current');
      document.querySelector('#student').textContent = student.name + ' · ' + student.studentId;
      document.querySelector('#logout').hidden = false;
      document.querySelector('#merge-message').textContent = sessionStorage.getItem('demo7.mergeMessage') || '';
      sessionStorage.removeItem('demo7.mergeMessage');
      watchSession();
    }
    await loadCourses();
  } catch (error) {
    showMessage(error.message, true);
  }
})();
