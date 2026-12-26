const graphEl = document.getElementById('graph');

function words(text) {
  return new Set(
    (text || '').toLowerCase().split(/[^a-zа-яё0-9]+/).filter(w => w.length > 2)
  );
}

async function loadGraph() {
  try {
    const r = await fetch('/api/memory');
    const j = await r.json();
    render(j.facts || []);
  } catch (e) {
    graphEl.textContent = 'Failed to load memory: ' + e;
  }
}

function render(facts) {
  graphEl.innerHTML = '';
  if (!facts.length) {
    graphEl.textContent = 'Memory is empty. The agent will store facts over time.';
    return;
  }

  const w = graphEl.clientWidth || 800;
  const h = graphEl.clientHeight || 520;
  const cx = w / 2, cy = h / 2;
  const rx = w * 0.38, ry = h * 0.38;
  const n = facts.length;

  const pos = facts.map((f, i) => {
    const angle = (2 * Math.PI * i) / n - Math.PI / 2;
    return { x: cx + rx * Math.cos(angle), y: cy + ry * Math.sin(angle) };
  });

  // edges: facts sharing at least one keyword
  const svgNS = 'http://www.w3.org/2000/svg';
  const svg = document.createElementNS(svgNS, 'svg');
  svg.setAttribute('id', 'svg');
  for (let i = 0; i < n; i++) {
    const a = words(facts[i].content);
    for (let j = i + 1; j < n; j++) {
      const b = words(facts[j].content);
      let shared = false;
      for (const w of a) if (b.has(w)) { shared = true; break; }
      if (!shared) continue;
      const line = document.createElementNS(svgNS, 'line');
      line.setAttribute('x1', pos[i].x); line.setAttribute('y1', pos[i].y);
      line.setAttribute('x2', pos[j].x); line.setAttribute('y2', pos[j].y);
      line.setAttribute('stroke', '#2b4c73');
      line.setAttribute('stroke-width', '1.2');
      svg.appendChild(line);
    }
  }
  graphEl.appendChild(svg);

  facts.forEach((f, i) => {
    const div = document.createElement('div');
    div.className = 'node' + (i === 0 ? ' core' : '');
    div.style.left = pos[i].x + 'px';
    div.style.top = pos[i].y + 'px';
    div.title = f.content;
    div.textContent = f.content.length > 70 ? f.content.slice(0, 70) + '...' : f.content;
    graphEl.appendChild(div);
  });
}

loadGraph();
