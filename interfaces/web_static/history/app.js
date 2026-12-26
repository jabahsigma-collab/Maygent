const listEl = document.getElementById('sessions');

async function loadSessions() {
  try {
    const r = await fetch('/api/sessions');
    const j = await r.json();
    render(j.sessions || []);
  } catch (e) {
    listEl.textContent = 'Failed to load sessions: ' + e;
  }
}

function render(sessions) {
  listEl.innerHTML = '';
  if (!sessions.length) {
    listEl.textContent = 'No sessions yet. Start chatting!';
    return;
  }
  for (const s of sessions) {
    const row = document.createElement('div');
    row.className = 'session';

    const id = document.createElement('span');
    id.className = 'id';
    id.textContent = '#' + s.id;

    const title = document.createElement('span');
    title.className = 'title';
    title.textContent = s.title || 'New chat';

    const cont = document.createElement('button');
    cont.className = 'continue';
    cont.textContent = 'Continue';

    const del = document.createElement('button');
    del.className = 'delete';
    del.textContent = 'Delete';

    cont.addEventListener('click', () => {
      localStorage.setItem('maygent_session', String(s.id));
      location.href = '/';
    });
    del.addEventListener('click', async () => {
      await fetch('/api/sessions/' + s.id + '/delete', {method:'POST'});
      loadSessions();
    });
    row.addEventListener('click', async () => {
      const viewer = document.getElementById('viewer') || document.createElement('div');
      if (!viewer.id) {
        viewer.id = 'viewer';
        viewer.className = 'viewer';
        listEl.after(viewer);
      }
      const r = await fetch('/api/sessions/' + s.id);
      const j = await r.json();
      viewer.innerHTML = '';
      for (const m of (j.messages || [])) {
        const div = document.createElement('div');
        div.className = 'm ' + m.role;
        div.textContent = m.role + ': ' + (m.content || '');
        viewer.appendChild(div);
      }
    });

    row.appendChild(id);
    row.appendChild(title);
    row.appendChild(cont);
    row.appendChild(del);
    listEl.appendChild(row);
  }
}

loadSessions();
