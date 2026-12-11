document.body.classList.add('is-panel');

const el = id => document.getElementById(id);
const SVG_NS = 'http://www.w3.org/2000/svg';
const WINDOW_MS = 60000;
const history = Object.create(null);

let timer;
let appliedSig = '';
let activePageIdx = 0;
let lastState = null;
let currentConfig = {
  clock24h: true,
  showDial: true,
  pages: [
    {
      id: 'page-1',
      name: 'Главная',
      tiles: [
        {id: 'clock', label: 'Часы', color: '#e6f4d0', enabled: true, x: 0, y: 0, w: 5, h: 6},
        {id: 'cpu', label: 'Процессор', color: '#a4edbd', enabled: true, x: 5, y: 0, w: 7, h: 3},
        {id: 'memory', label: 'Память', color: '#f4c996', enabled: true, x: 5, y: 3, w: 7, h: 3}
      ]
    }
  ]
};

function formatMetric(id, v) {
  if (v === undefined || v === null || v < 0) return '—';
  if (id === 'temp') return v + '°';
  if (id === 'net') return v >= 1024 ? (v / 1024).toFixed(1) + ' МБ/с' : v + ' КБ/с';
  if (id === 'uptime') {
    const d = Math.floor(v / 86400);
    const h = Math.floor((v % 86400) / 3600);
    const m = Math.floor((v % 3600) / 60);
    if (d > 0) return d + 'д ' + h + 'ч';
    if (h > 0) return h + 'ч ' + m + 'м';
    return m + 'м';
  }
  return v <= 100 ? v + '%' : '—';
}

function updateClock(cfg) {
  const dateEl = el('clockDate');
  const timeEl = el('clock');
  const dial = el('dial');
  if (!dateEl || !timeEl || !dial) return;
  const now = new Date();
  dateEl.textContent = now.toLocaleDateString('ru-RU', {weekday: 'short', day: 'numeric', month: 'long'});
  timeEl.textContent = now.toLocaleTimeString('ru-RU', {
    hour: '2-digit',
    minute: '2-digit',
    hour12: !cfg.clock24h
  });
  dial.hidden = !cfg.showDial;
  if (!cfg.showDial) return;
  dial.textContent = '';
  for (let i = 0; i < 60; i++) {
    const line = document.createElementNS(SVG_NS, 'line');
    const a = (i * 6) * Math.PI / 180;
    const r1 = i % 5 === 0 ? 38 : 44;
    const r2 = 48;
    line.setAttribute('x1', (50 + r1 * Math.sin(a)).toFixed(1));
    line.setAttribute('y1', (50 - r1 * Math.cos(a)).toFixed(1));
    line.setAttribute('x2', (50 + r2 * Math.sin(a)).toFixed(1));
    line.setAttribute('y2', (50 - r2 * Math.cos(a)).toFixed(1));
    line.setAttribute('stroke', '#9aad96');
    line.setAttribute('stroke-width', i % 5 === 0 ? '2.5' : '1.2');
    dial.appendChild(line);
  }
  const min = now.getMinutes();
  const hr = (now.getHours() % 12) + min / 60;
  const hand = (deg, len, w) => {
    const rad = deg * Math.PI / 180;
    const l = document.createElementNS(SVG_NS, 'line');
    l.setAttribute('x1', '50');
    l.setAttribute('y1', '50');
    l.setAttribute('x2', (50 + len * Math.sin(rad)).toFixed(1));
    l.setAttribute('y2', (50 - len * Math.cos(rad)).toFixed(1));
    l.setAttribute('stroke', '#1a3027');
    l.setAttribute('stroke-width', w);
    l.setAttribute('stroke-linecap', 'round');
    dial.appendChild(l);
  };
  hand(hr * 30, 23, '3');
  hand(min * 6, 34, '2');
  const dot = document.createElementNS(SVG_NS, 'circle');
  dot.setAttribute('cx', '50');
  dot.setAttribute('cy', '50');
  dot.setAttribute('r', '2.5');
  dot.setAttribute('fill', '#1a3027');
  dial.appendChild(dot);
}

function applyGridPos(node, tile) {
  const x = Math.max(0, Math.min(11, tile.x || 0));
  const y = Math.max(0, Math.min(5, tile.y || 0));
  const w = Math.max(1, Math.min(12 - x, tile.w || 4));
  const h = Math.max(1, Math.min(6 - y, tile.h || 3));
  node.style.gridColumn = `${x + 1} / span ${w}`;
  node.style.gridRow = `${y + 1} / span ${h}`;
}

function getPages(cfg) {
  if (cfg && Array.isArray(cfg.pages) && cfg.pages.length > 0) return cfg.pages;
  if (cfg && Array.isArray(cfg.tiles)) return [{id: 'page-1', name: 'Главная', tiles: cfg.tiles}];
  return currentConfig.pages;
}

function switchPage(delta) {
  const pages = getPages(currentConfig);
  if (pages.length <= 1) return;
  const next = Math.max(0, Math.min(pages.length - 1, activePageIdx + delta));
  if (next === activePageIdx) return;
  activePageIdx = next;
  appliedSig = '';
  if (lastState) renderState(lastState);
}

function renderPageTabs(pages) {
  const bar = el('panelPages');
  bar.textContent = '';
  if (pages.length <= 1) {
    bar.hidden = true;
    return;
  }
  bar.hidden = false;
  pages.forEach((p, idx) => {
    const dot = document.createElement('button');
    dot.type = 'button';
    dot.className = 'panel-page-dot' + (idx === activePageIdx ? ' active' : '');
    dot.title = p.name || ('Страница ' + (idx + 1));
    dot.setAttribute('aria-label', dot.title);
    dot.onclick = () => {
      activePageIdx = idx;
      appliedSig = '';
      if (lastState) renderState(lastState);
    };
    bar.appendChild(dot);
  });
}

function applyConfig(cfg) {
  if (!cfg) return;
  const pages = getPages(cfg);
  if (activePageIdx >= pages.length) activePageIdx = 0;
  const sig = activePageIdx + '|' + JSON.stringify(cfg);
  if (sig === appliedSig) return;
  appliedSig = sig;
  currentConfig = cfg;

  renderPageTabs(pages);
  const page = pages[activePageIdx];
  const dash = el('dash');
  dash.textContent = '';

  for (const tile of (page.tiles || [])) {
    if (tile.enabled === false) continue;
    if (tile.id === 'clock') {
      const card = document.createElement('div');
      card.className = 'clock-card';
      applyGridPos(card, tile);
      const head = document.createElement('div');
      head.className = 'clock-head';
      const dateSpan = document.createElement('span');
      dateSpan.id = 'clockDate';
      dateSpan.className = 'clock-date';
      const dial = document.createElementNS(SVG_NS, 'svg');
      dial.id = 'dial';
      dial.setAttribute('class', 'dial');
      dial.setAttribute('viewBox', '0 0 100 100');
      dial.setAttribute('aria-hidden', 'true');
      head.append(dateSpan, dial);
      const timeDiv = document.createElement('div');
      timeDiv.id = 'clock';
      timeDiv.className = 'clock-time';
      card.append(head, timeDiv);
      dash.appendChild(card);
      continue;
    }

    const card = document.createElement('div');
    card.className = 'tile-card';
    card.dataset.id = tile.id;
    card.dataset.color = tile.color || '#a4edbd';
    applyGridPos(card, tile);

    const meta = document.createElement('div');
    meta.className = 'tile-meta';
    const lbl = document.createElement('div');
    lbl.className = 'tile-label';
    lbl.textContent = tile.label || tile.id;
    const val = document.createElement('div');
    val.className = 'tile-val';
    val.style.color = tile.color || '#a4edbd';
    val.textContent = '—';
    meta.append(lbl, val);
    card.appendChild(meta);

    if (tile.id !== 'uptime' && (tile.w || 4) >= 4 && (tile.h || 3) >= 2) {
      const svg = document.createElementNS(SVG_NS, 'svg');
      svg.setAttribute('class', 'tile-chart');
      svg.setAttribute('viewBox', '0 0 180 48');
      svg.setAttribute('preserveAspectRatio', 'none');
      card.appendChild(svg);
    }
    dash.appendChild(card);
  }
}

function drawChart(svg, id, color) {
  if (!svg) return;
  svg.textContent = '';
  for (const y of [4, 24, 44]) {
    const g = document.createElementNS(SVG_NS, 'line');
    g.setAttribute('x1', '0');
    g.setAttribute('y1', String(y));
    g.setAttribute('x2', '180');
    g.setAttribute('y2', String(y));
    g.setAttribute('stroke', '#344139');
    g.setAttribute('stroke-width', '1');
    svg.appendChild(g);
  }
  const list = history[id];
  if (!list || list.length === 0) return;
  const end = list[list.length - 1].t;
  let maxVal = 100;
  if (id === 'net') {
    maxVal = 10;
    for (const p of list) if (p.v > maxVal) maxVal = p.v;
  }
  const pts = list.map(p => {
    const x = 176 - ((end - p.t) * 172 / WINDOW_MS);
    const y = 44 - (Math.min(maxVal, Math.max(0, p.v)) * 40 / maxVal);
    return [x.toFixed(1), y.toFixed(1)];
  });
  const poly = pts.map(p => p[0] + ',' + p[1]).join(' ');
  const area = document.createElementNS(SVG_NS, 'polygon');
  area.setAttribute('points', `${pts[0][0]},44 ${poly} ${pts[pts.length - 1][0]},44`);
  area.setAttribute('fill', color || '#a4edbd');
  area.setAttribute('fill-opacity', '0.14');
  const line = document.createElementNS(SVG_NS, 'polyline');
  line.setAttribute('points', poly);
  line.setAttribute('fill', 'none');
  line.setAttribute('stroke', color || '#a4edbd');
  line.setAttribute('stroke-width', '2');
  line.setAttribute('stroke-linejoin', 'round');
  const dot = document.createElementNS(SVG_NS, 'circle');
  dot.setAttribute('cx', pts[pts.length - 1][0]);
  dot.setAttribute('cy', pts[pts.length - 1][1]);
  dot.setAttribute('r', '3');
  dot.setAttribute('fill', color || '#a4edbd');
  svg.append(area, line, dot);
}

function recordSample(id, v) {
  if (v === undefined || v === null || v < 0) return;
  if (id !== 'net' && id !== 'temp' && v > 100) return;
  const now = Date.now();
  let list = history[id] || (history[id] = []);
  if (list.length > 0 && now - list[list.length - 1].t > 6000) list = history[id] = [];
  while (list.length > 0 && now - list[0].t > WINDOW_MS) list.shift();
  list.push({t: now, v: id === 'temp' ? Math.min(100, v) : v});
}

function renderState(state) {
  el('title').textContent = state.host;
  applyConfig(state.config || currentConfig);
  updateClock(currentConfig);

  for (const card of el('dash').querySelectorAll('.tile-card')) {
    const id = card.dataset.id;
    const val = state[id];
    card.querySelector('.tile-val').textContent = formatMetric(id, val);
    if (id !== 'uptime') {
      drawChart(card.querySelector('.tile-chart'), id, card.dataset.color || '#a4edbd');
    }
  }
}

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
    lastState = state;
    for (const id of ['cpu', 'memory', 'swap', 'disk', 'temp', 'net']) {
      recordSample(id, state[id]);
    }
    renderState(state);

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
    const response = await fetch('/api/pair', {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({code: el('code').value})
    });
    if (response.ok) return refresh();
    el('status').textContent = response.status === 429
      ? 'Подождите минуту и попробуйте снова.'
      : 'Проверьте код или обновите страницу на ПК.';
  } catch {
    el('status').textContent = 'Компьютер недоступен.';
  }
};

let swipeStart = null;
el('dash').addEventListener('touchstart', e => {
  if (e.touches.length === 1) swipeStart = {x: e.touches[0].clientX, y: e.touches[0].clientY};
}, {passive: true});
el('dash').addEventListener('touchend', e => {
  if (!swipeStart || e.changedTouches.length !== 1) return;
  const dx = e.changedTouches[0].clientX - swipeStart.x;
  const dy = e.changedTouches[0].clientY - swipeStart.y;
  swipeStart = null;
  if (Math.abs(dx) > 48 && Math.abs(dx) > Math.abs(dy) * 1.5) {
    switchPage(dx < 0 ? 1 : -1);
  }
}, {passive: true});

document.addEventListener('visibilitychange', refresh);
refresh();
