const chat = document.getElementById('chat');
const input = document.getElementById('input');
const send = document.getElementById('send');
const streamBox = document.getElementById('stream');
const statusEl = document.getElementById('status');
let busy = false;

function currentSession() {
  const sid = localStorage.getItem('maygent_session');
  return sid ? parseInt(sid, 10) : null;
}

function loadSessionIntoView() {
  const sid = currentSession();
  if (sid) {
    statusEl.textContent = (statusEl.textContent || '') + ' | session #' + sid;
  }
}

document.getElementById('newchat').addEventListener('click', async () => {
  try {
    const r = await fetch('/api/sessions/new', {
      method: 'POST', headers: {'Content-Type':'application/json'},
      body: JSON.stringify({title: 'New chat'})
    });
    const j = await r.json();
    localStorage.setItem('maygent_session', String(j.id));
    location.reload();
  } catch (e) {
    alert('Failed: ' + e);
  }
});

function addMsg(role, text) {
  const div = document.createElement('div');
  div.className = 'msg ' + role;
  div.textContent = text;
  chat.appendChild(div);
  chat.scrollTop = chat.scrollHeight;
  return div;
}

async function loadStatus() {
  try {
    const r = await fetch('/api/status');
    const j = await r.json();
    statusEl.textContent = j.provider + ' | ' + j.model + ' | ' + j.device;
  } catch (e) {
    statusEl.textContent = 'offline';
  }
}

async function sendMessage() {
  const text = input.value.trim();
  if (!text || busy) return;
  busy = true; send.disabled = true;
  input.value = '';
  sentHistory.push(text);
  histIndex = -1;
  addMsg('user', text);

  if (streamBox.checked) {
    await sendStream(text);
  } else {
    const assistant = addMsg('assistant', '');
    const spin = document.createElement('span');
    spin.className = 'spinner';
    assistant.appendChild(spin);
    try {
      const sid = currentSession();
      const r = await fetch('/api/chat', {
        method: 'POST', headers: {'Content-Type':'application/json'},
        body: JSON.stringify({message: text, session_id: sid})
      });
      const j = await r.json();
      assistant.textContent = j.reply || j.error || '(no reply)';
    } catch (e) {
      assistant.textContent = 'Error: ' + e;
    }
  }
  busy = false; send.disabled = false;
  chat.scrollTop = chat.scrollHeight;
  input.focus();
}

async function sendStream(text) {
  const assistant = addMsg('assistant', '');
  try {
    const sid = currentSession();
    const r = await fetch('/api/stream', {
      method: 'POST', headers: {'Content-Type':'application/json'},
      body: JSON.stringify({message: text, session_id: sid})
    });
    const reader = r.body.getReader();
    const decoder = new TextDecoder();
    let buffer = '';
    while (true) {
      const {done, value} = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, {stream:true});
      const lines = buffer.split('\n');
      buffer = lines.pop();
      for (const line of lines) {
        if (line.startsWith('data: ')) {
          const payload = line.slice(6);
          if (payload !== '[DONE]') assistant.textContent += payload;
        }
      }
    }
    if (!assistant.textContent) assistant.textContent = '(no reply)';
  } catch (e) {
    assistant.textContent = 'Stream error: ' + e;
  }
}

send.addEventListener('click', sendMessage);

// Hotkeys: Enter = send, Shift+Enter = new line, Ctrl+ArrowUp = previous message
let sentHistory = [];
let histIndex = -1;
input.addEventListener('keydown', e => {
  if (e.key === 'Enter' && !e.shiftKey) {
    e.preventDefault();
    sendMessage();
    return;
  }
  if (e.ctrlKey && e.key === 'ArrowUp') {
    e.preventDefault();
    if (sentHistory.length) {
      if (histIndex === -1) histIndex = sentHistory.length - 1;
      else histIndex = Math.max(0, histIndex - 1);
      input.value = sentHistory[histIndex];
    }
    return;
  }
  if (e.ctrlKey && e.key === 'ArrowDown') {
    e.preventDefault();
    if (histIndex !== -1) {
      histIndex += 1;
      input.value = histIndex >= sentHistory.length ? '' : sentHistory[histIndex];
      if (histIndex >= sentHistory.length) histIndex = -1;
    }
    return;
  }
  if (e.key !== 'ArrowUp' && e.key !== 'ArrowDown') histIndex = -1;
});

loadStatus();
loadSessionIntoView();
