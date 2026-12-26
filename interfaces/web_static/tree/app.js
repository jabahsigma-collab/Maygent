const treeEl = document.getElementById('tree');

async function loadTree() {
  try {
    const r = await fetch('/api/tree');
    const j = await r.json();
    renderTree(j.tree || []);
  } catch (e) {
    treeEl.textContent = 'Failed to load tree: ' + e;
  }
}

function renderTree(nodes) {
  if (!nodes.length) {
    treeEl.textContent = 'No subagents yet. Ask the agent to delegate a task.';
    return;
  }
  // nodes: [{id, parent_id, task}]
  const roots = nodes.filter(n => !n.parent_id);
  const childrenOf = parentId => nodes.filter(n => n.parent_id === parentId);

  function renderNode(n, isRoot) {
    const div = document.createElement('div');
    div.className = 'node' + (isRoot ? ' root' : '');
    div.innerHTML = '<span class="id">' + n.id + '</span><span class="task"></span>';
    div.querySelector('.task').textContent = n.task || '(task)';
    treeEl.appendChild(div);

    const kids = childrenOf(n.id);
    if (kids.length) {
      const wrap = document.createElement('div');
      wrap.className = 'children';
      kids.forEach(k => renderNode(k, false));
      treeEl.appendChild(wrap);
    }
  }

  treeEl.innerHTML = '';
  roots.forEach(r => renderNode(r, true));
  // nodes without a root parent (should not happen) are shown as roots too
  nodes.filter(n => !n.parent_id && !roots.includes(n)).forEach(n => renderNode(n, true));
}

loadTree();


const a2aEl = document.getElementById('a2a');

async function loadA2A() {
  try {
    const r = await fetch('/api/a2a');
    const j = await r.json();
    renderA2A(j.runs || []);
  } catch (e) {
    a2aEl.textContent = 'Failed to load A2A runs: ' + e;
  }
}

function renderA2A(runs) {
  a2aEl.innerHTML = '';
  if (!runs.length) {
    a2aEl.textContent = 'No agent-to-agent discussions yet.';
    return;
  }
  for (const run of runs) {
    const card = document.createElement('div');
    card.className = 'a2a-card';
    const head = document.createElement('div');
    head.className = 'a2a-head';
    head.textContent = '[' + run.id + '] ' + (run.topic || 'discussion') + ' - ' + (run.agents || []).join(' vs ');
    card.appendChild(head);
    for (const m of (run.messages || [])) {
      const line = document.createElement('div');
      line.className = 'a2a-line';
      line.textContent = m.agent + ': ' + (m.text || '').slice(0, 220);
      card.appendChild(line);
    }
    a2aEl.appendChild(card);
  }
}

loadA2A();
