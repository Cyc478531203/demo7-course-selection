// HTTP 方法表达操作；查询参数放 URL，POST 表单放请求体，DELETE/PUT 使用资源路径。
async function request(url, method = 'GET', data) {
  const options = { method };
  if (data) options.body = new URLSearchParams(data);
  const response = await fetch(url, options);
  const result = await response.json();
  console.log(method, url, 'HTTP', response.status, result);
  if (!response.ok) {
    if (response.status === 401) {
      if (result.code === 'SESSION_REPLACED') location.replace('index.html?reason=session-replaced');
      if (result.code === 'LOGIN_REQUIRED') location.replace('index.html');
    }
    const error = new Error(result.message || '请求失败');
    error.status = response.status;
    throw error;
  }
  return result;
}

function showMessage(text, isError = false) {
  const element = document.querySelector('#message');
  element.textContent = text;
  element.classList.toggle('error', isError);
}
