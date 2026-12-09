const el = id => document.getElementById(id);
let timer;
async function refresh() {
  clearTimeout(timer);
  if (document.hidden) return;
  try {
    const response = await fetch('/api/state');
    if (response.status === 401) {
      el('pair').hidden = false;
      el('metrics').hidden = true;
      el('status').textContent = '';
      return;
    }
    if (!response.ok) throw Error();
    const state = await response.json();
    el('title').textContent = state.host;
    el('cpu').textContent = state.cpu < 0 ? '…' : state.cpu + '%';
    el('mem').textContent = state.memory + '%';
    el('clock').textContent = new Date().toLocaleTimeString();
    el('metrics').hidden = false;
    el('pair').hidden = true;
    el('status').textContent = '';
  } catch {
    el('status').textContent = 'Связь потеряна. Повторяем подключение…';
  }
  timer = setTimeout(refresh, 2000);
}
el('pair').onsubmit = async event => {
  event.preventDefault();
  try {
    const response = await fetch('/api/pair', {method:'POST', headers:{'Content-Type':'application/json'}, body:JSON.stringify({code:el('code').value})});
    if (response.ok) return refresh();
    el('status').textContent = response.status === 429 ? 'Подождите минуту и попробуйте снова.' : 'Проверьте код или обновите страницу на ПК.';
  } catch {
    el('status').textContent = 'Компьютер недоступен.';
  }
};
document.addEventListener('visibilitychange', refresh);
refresh();
