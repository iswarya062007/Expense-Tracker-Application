const form = document.getElementById('form');
const rows = document.getElementById('rows');

async function post(url, data) {
  const res = await fetch(url, { method: 'POST', body: new URLSearchParams(data) });
  if (res.status === 401) location.href = 'login.html';
  return res;
}

async function load() {
  const res = await fetch('/api/expenses');
  if (res.status === 401) {
    location.href = 'login.html';
    return;
  }
  let total = 0;
  rows.textContent = '';
  for (const line of (await res.text()).split('\n').filter(Boolean)) {
    const [id, date, category, amount, note] = line.split('\t');
    total += Number(amount);
    const tr = rows.insertRow();
    for (const value of [date, decodeURIComponent(category), Number(amount).toFixed(2), decodeURIComponent(note)]) {
      tr.insertCell().textContent = value;
    }
    const button = document.createElement('button');
    button.textContent = 'Delete';
    button.onclick = async () => {
      await post('/api/delete', { id });
      load();
    };
    tr.insertCell().appendChild(button);
  }
  document.getElementById('total').textContent = total.toFixed(2);
}

form.addEventListener('submit', async (e) => {
  e.preventDefault();
  const res = await post('/api/add', new FormData(form));
  document.getElementById('msg').textContent = res.ok ? '' : await res.text();
  if (res.ok) form.reset();
  load();
});

document.getElementById('logout').onclick = async () => {
  await post('/api/logout', {});
  location.href = 'login.html';
};

load();
