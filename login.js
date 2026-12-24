const form = document.getElementById('form');
const msg = document.getElementById('msg');

form.addEventListener('submit', async (e) => {
  e.preventDefault();
  const action = e.submitter ? e.submitter.value : 'login';
  const res = await fetch('/api/' + action, {
    method: 'POST',
    body: new URLSearchParams(new FormData(form))
  });
  if (res.ok && action === 'login') {
    location.href = 'dashboard.html';
  } else {
    msg.textContent = await res.text();
  }
});
