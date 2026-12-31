if (new URLSearchParams(location.search).get('reason') === 'session-replaced') {
  showMessage('账号已在其他会话登录，请重新登录。', true);
}

document.querySelector('#login-form').addEventListener('submit', async event => {
  event.preventDefault();
  const button = event.currentTarget.querySelector('button');
  const data = new FormData(event.currentTarget);
  button.disabled = true;
  showMessage('正在登录…');
  try {
    const result = await request('api/sessions', 'POST', data);
    sessionStorage.setItem('demo7.mergeMessage', result.mergeMessage || '');
    location.href = 'courses.html';
  } catch (error) {
    showMessage(error.message, true);
  } finally {
    button.disabled = false;
  }
});
