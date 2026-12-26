const saveBtn = document.getElementById('save');
const saveStatus = document.getElementById('save_status');

// id -> dot path inside config.json
const UI_MAP = {
  auto_memory: 'features.auto_memory',
  auto_memory_every: 'features.auto_memory_every',
  auto_skills: 'features.auto_skills',
  auto_skills_min_tools: 'features.auto_skills_min_tools',
  cli_streaming: 'features.cli_streaming',
  browser: 'features.browser',
  github_enabled: 'features.github.enabled',
  github_token: 'features.github.token',
  telegram_enabled: 'features.telegram.enabled',
  telegram_token: 'features.telegram.token',
  session_search: 'features.session_search',
  session_search_top: 'features.session_search_top',
  compress: 'features.compress',
  compress_threshold: 'features.compress_threshold',
  subagents: 'features.subagents',
  subagents_max: 'features.subagents_max',
  mcp: 'features.mcp',
  cron: 'features.cron',
  plugins: 'features.plugins',
  embeddings: 'features.embeddings',
  history: 'features.history',
  routing: 'features.routing',
  goals: 'features.goals',
  a2a: 'features.a2a',
  trajectory: 'features.trajectory',
  api_server: 'features.api_server',
  notifications: 'features.notifications',
  briefing: 'features.briefing',
  documents: 'features.documents',
  memory_graph: 'features.memory_graph',
  safety_confirm: 'features.safety_confirm',
  routing_simple_model: 'routing.simple_model',
  routing_complex_model: 'routing.complex_model',
  routing_complex_keywords: 'routing.complex_keywords',
  notifications_channel: 'notifications.channel'
};

let fullConfig = {};

async function loadSettings() {
  try {
    const r = await fetch('/api/settings');
    const j = await r.json();
    fullConfig = j;
    applyValues(j);
    document.getElementById('mcp_servers').value =
      j.mcp_servers ? JSON.stringify(j.mcp_servers, null, 2) : '{}';
    document.getElementById('cron_jobs').value =
      j.cron_jobs ? JSON.stringify(j.cron_jobs, null, 2) : '[]';
  } catch (e) {
    saveStatus.textContent = 'Failed to load settings: ' + e;
  }
}

function applyValues(config) {
  for (const [id, key] of Object.entries(UI_MAP)) {
    const el = document.getElementById(id);
    if (!el) continue;
    let value = getPath(config, key);
    if (key === 'routing.complex_keywords') {
      value = Array.isArray(value) ? value.join(', ') : (value || '');
    }
    if (el.type === 'checkbox') el.checked = !!value;
    else if (el.type === 'number') el.value = (value === undefined || value === '') ? '' : value;
    else el.value = (value === undefined || value === '') ? '' : value;
  }
}

function getPath(obj, key) {
  return key.split('.').reduce((acc, part) =>
    (acc && typeof acc === 'object' && part in acc) ? acc[part] : undefined, obj);
}

function setPath(obj, key, value) {
  const parts = key.split('.');
  let node = obj;
  for (let i = 0; i < parts.length - 1; i++) {
    if (!node[parts[i]] || typeof node[parts[i]] !== 'object') node[parts[i]] = {};
    node = node[parts[i]];
  }
  node[parts[parts.length - 1]] = value;
}

function collectSettings() {
  const payload = { features: {}, routing: {}, notifications: {} };
  for (const [id, key] of Object.entries(UI_MAP)) {
    const el = document.getElementById(id);
    if (!el) continue;
    let value;
    if (el.type === 'checkbox') value = el.checked;
    else if (el.type === 'number') value = parseInt(el.value, 10) || 0;
    else value = el.value;

    if (key === 'routing.complex_keywords') {
      value = String(value).split(',').map(s => s.trim()).filter(Boolean);
    }

    if (key.startsWith('features.')) {
      setPath(payload.features, key.slice('features.'.length), value);
    } else if (key.startsWith('routing.')) {
      setPath(payload.routing, key.slice('routing.'.length), value);
    } else if (key.startsWith('notifications.')) {
      setPath(payload.notifications, key.slice('notifications.'.length), value);
    }
  }
  return payload;
}

async function saveSettings() {
  saveBtn.disabled = true;
  saveStatus.textContent = 'Saving...';
  const payload = collectSettings();
  try {
    payload.mcp_servers = JSON.parse(document.getElementById('mcp_servers').value || '{}');
  } catch (e) {
    saveStatus.textContent = 'MCP JSON invalid: ' + e;
    saveBtn.disabled = false;
    return;
  }
  try {
    payload.cron_jobs = JSON.parse(document.getElementById('cron_jobs').value || '[]');
  } catch (e) {
    saveStatus.textContent = 'Cron JSON invalid: ' + e;
    saveBtn.disabled = false;
    return;
  }
  try {
    const r = await fetch('/api/settings', {
      method: 'POST',
      headers: {'Content-Type':'application/json'},
      body: JSON.stringify(payload)
    });
    const j = await r.json();
    saveStatus.textContent = j.ok ? ('Saved at ' + new Date().toLocaleTimeString())
                                  : ('Error: ' + (j.error || 'unknown'));
  } catch (e) {
    saveStatus.textContent = 'Error: ' + e;
  }
  saveBtn.disabled = false;
}

saveBtn.addEventListener('click', saveSettings);
loadSettings();
