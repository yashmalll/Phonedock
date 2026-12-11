const q = id => document.getElementById(id);
const COLS = 12;
const ROWS = 6;

const CATALOG = [
  {id: 'clock', label: 'Часы', color: '#e6f4d0', w: 5, h: 6},
  {id: 'cpu', label: 'Процессор', color: '#a4edbd', w: 7, h: 3},
  {id: 'memory', label: 'Память', color: '#f4c996', w: 7, h: 3},
  {id: 'swap', label: 'Подкачка', color: '#f0a6ca', w: 4, h: 3},
  {id: 'disk', label: 'Диск', color: '#8cc8ff', w: 4, h: 3},
  {id: 'temp', label: 'Температура', color: '#f29ca3', w: 4, h: 3},
  {id: 'net', label: 'Сеть', color: '#d4b5ff', w: 4, h: 3},
  {id: 'uptime', label: 'Аптайм', color: '#eef6eb', w: 4, h: 2}
];

const DEFAULTS = {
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

const TEMPLATES = {
  overview: DEFAULTS.pages[0],
  monitor: {
    name: 'Системный монитор',
    tiles: ['cpu', 'memory', 'swap', 'disk', 'temp', 'net'].map((id, index) => {
      const {label, color} = CATALOG.find(tile => tile.id === id);
      return {id, label, color, enabled: true, x: (index % 3) * 4, y: Math.floor(index / 3) * 3, w: 4, h: 3};
    })
  }
};

let config = structuredClone(DEFAULTS);
let activePageIdx = 0;
let selectedIdx = 0;
let dragState = null;

function clamp(v, min, max) { return Math.max(min, Math.min(max, v)); }

function currentPage() {
  if (!config.pages || config.pages.length === 0) config = structuredClone(DEFAULTS);
  activePageIdx = clamp(activePageIdx, 0, config.pages.length - 1);
  return config.pages[activePageIdx];
}

function normalizeTile(t) {
  t.w = clamp(parseInt(t.w, 10) || 1, 1, COLS);
  t.h = clamp(parseInt(t.h, 10) || 1, 1, ROWS);
  t.x = clamp(parseInt(t.x, 10) || 0, 0, COLS - t.w);
  t.y = clamp(parseInt(t.y, 10) || 0, 0, ROWS - t.h);
}

function findFreeSpot(tiles, w, h) {
  for (let y = 0; y <= ROWS - h; y++) {
    for (let x = 0; x <= COLS - w; x++) {
      const overlaps = tiles.some(t => x < t.x + t.w && x + w > t.x && y < t.y + t.h && y + h > t.y);
      if (!overlaps) return {x, y};
    }
  }
  return {x: 0, y: 0};
}

function addWidget(proto, atX, atY) {
  const page = currentPage();
  if (page.tiles.length >= 24 || (proto.id === 'clock' && page.tiles.some(tile => tile.id === 'clock'))) return;
  const w = proto.w;
  const h = proto.h;
  const pos = (atX !== undefined && atY !== undefined)
    ? {x: clamp(atX, 0, COLS - w), y: clamp(atY, 0, ROWS - h)}
    : findFreeSpot(page.tiles, w, h);
  page.tiles.push({
    id: proto.id,
    label: proto.label,
    color: proto.color,
    enabled: true,
    x: pos.x,
    y: pos.y,
    w,
    h
  });
  selectedIdx = page.tiles.length - 1;
  render();
}

function addPage(name, tiles = []) {
  if (config.pages.length >= 10) return;
  config.pages.push({id: 'page-' + Date.now(), name, tiles: structuredClone(tiles)});
  activePageIdx = config.pages.length - 1;
  selectedIdx = tiles.length ? 0 : -1;
  render();
}

function renderPages() {
  const bar = q('pageBar');
  bar.textContent = '';
  config.pages.forEach((p, idx) => {
    const tab = document.createElement('button');
    tab.type = 'button';
    tab.className = 'page-tab' + (idx === activePageIdx ? ' active' : '');
    const nameSpan = document.createElement('span');
    nameSpan.textContent = p.name || ('Страница ' + (idx + 1));
    tab.appendChild(nameSpan);
    tab.onclick = () => {
      activePageIdx = idx;
      selectedIdx = 0;
      render();
    };
    tab.ondblclick = () => {
      const next = prompt('Название страницы:', p.name);
      if (next && next.trim()) {
        p.name = next.trim().slice(0, 20);
        render();
      }
    };
    if (config.pages.length > 1) {
      const del = document.createElement('span');
      del.className = 'page-tab-del';
      del.textContent = '×';
      del.title = 'Удалить страницу';
      del.onclick = e => {
        e.stopPropagation();
        config.pages.splice(idx, 1);
        activePageIdx = clamp(activePageIdx, 0, config.pages.length - 1);
        selectedIdx = 0;
        render();
      };
      tab.appendChild(del);
    }
    bar.appendChild(tab);
  });

  if (config.pages.length < 10) {
    const add = document.createElement('button');
    add.type = 'button';
    add.className = 'add-chip';
    add.textContent = '+ Страница';
    add.onclick = () => addPage('Страница ' + (config.pages.length + 1));
    bar.appendChild(add);
  }
}

function renderPalette() {
  const bar = q('paletteBar');
  bar.textContent = '';
  const tiles = currentPage().tiles;
  for (const item of CATALOG) {
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'add-chip';
    btn.textContent = '+ ' + item.label;
    btn.disabled = tiles.length >= 24 || (item.id === 'clock' && tiles.some(tile => tile.id === 'clock'));
    btn.onclick = () => addWidget(item);
    bar.appendChild(btn);
  }
}

function renderGrid() {
  const page = currentPage();
  const grid = q('gridEditor');
  grid.textContent = '';
  page.tiles.forEach((tile, idx) => {
    normalizeTile(tile);
    const win = document.createElement('div');
    win.className = 'grid-win' + (tile.id === 'clock' ? ' clock' : '') + (idx === selectedIdx ? ' selected' : '');
    win.style.left = (tile.x / COLS * 100) + '%';
    win.style.top = (tile.y / ROWS * 100) + '%';
    win.style.width = (tile.w / COLS * 100) + '%';
    win.style.height = (tile.h / ROWS * 100) + '%';

    const inner = document.createElement('div');
    inner.className = 'grid-win-inner';
    if (tile.id !== 'clock') inner.style.borderColor = idx === selectedIdx ? '#b5eb8d' : (tile.color || '#344139');

    const head = document.createElement('div');
    head.className = 'grid-win-head';
    const title = document.createElement('div');
    title.className = 'grid-win-title';
    title.textContent = tile.label || tile.id;
    if (tile.id !== 'clock') title.style.color = tile.color || '#a4edbd';

    const delBtn = document.createElement('button');
    delBtn.type = 'button';
    delBtn.className = 'grid-win-del';
    delBtn.textContent = '×';
    delBtn.title = 'Удалить виджет';
    delBtn.onpointerdown = e => e.stopPropagation();
    delBtn.onclick = e => {
      e.stopPropagation();
      page.tiles.splice(idx, 1);
      selectedIdx = page.tiles.length > 0 ? clamp(selectedIdx, 0, page.tiles.length - 1) : -1;
      render();
    };
    head.append(title, delBtn);

    const dims = document.createElement('div');
    dims.className = 'grid-win-dims';
    dims.textContent = `${tile.w}×${tile.h} (${tile.x},${tile.y})`;

    const handle = document.createElement('div');
    handle.className = 'grid-resize';
    handle.title = 'Изменить размер';

    inner.append(head, dims);
    win.append(inner, handle);

    win.onpointerdown = e => {
      if (e.target === delBtn) return;
      e.preventDefault();
      selectedIdx = idx;
      const rect = grid.getBoundingClientRect();
      const mode = e.target === handle ? 'resize' : 'move';
      dragState = {
        tile,
        mode,
        startX: e.clientX,
        startY: e.clientY,
        origX: tile.x,
        origY: tile.y,
        origW: tile.w,
        origH: tile.h,
        cellW: rect.width / COLS,
        cellH: rect.height / ROWS
      };
      render();
    };
    grid.appendChild(win);
  });
}

function renderInspector() {
  const page = currentPage();
  const box = q('inspector');
  box.textContent = '';
  if (selectedIdx < 0 || selectedIdx >= page.tiles.length) {
    box.hidden = true;
    return;
  }
  box.hidden = false;
  const tile = page.tiles[selectedIdx];
  normalizeTile(tile);

  const name = document.createElement('input');
  name.type = 'text';
  name.maxLength = 24;
  name.value = tile.label;
  name.placeholder = 'Название виджета';
  name.setAttribute('aria-label', 'Название виджета');
  name.oninput = () => {
    tile.label = name.value;
    renderGrid();
  };

  const color = document.createElement('input');
  color.type = 'color';
  color.value = /^#[0-9a-f]{6}$/i.test(tile.color) ? tile.color : '#a4edbd';
  color.disabled = tile.id === 'clock';
  color.setAttribute('aria-label', 'Цвет виджета');
  color.oninput = () => {
    tile.color = color.value;
    renderGrid();
  };

  const coords = document.createElement('div');
  coords.className = 'tile-coords';
  const numInput = (key, min, max, labelText) => {
    const inp = document.createElement('input');
    inp.type = 'number';
    inp.min = String(min);
    inp.max = String(max);
    inp.value = String(tile[key]);
    inp.setAttribute('aria-label', labelText);
    inp.onchange = () => {
      tile[key] = parseInt(inp.value, 10) || min;
      normalizeTile(tile);
      render();
    };
    return inp;
  };
  coords.append('X:', numInput('x', 0, COLS - 1, 'X'), 'Y:', numInput('y', 0, ROWS - 1, 'Y'), 'W:', numInput('w', 1, COLS, 'Ширина'), 'H:', numInput('h', 1, ROWS, 'Высота'));

  const del = document.createElement('button');
  del.type = 'button';
  del.className = 'btn-secondary';
  del.textContent = 'Удалить';
  del.onclick = () => {
    page.tiles.splice(selectedIdx, 1);
    selectedIdx = page.tiles.length > 0 ? clamp(selectedIdx, 0, page.tiles.length - 1) : -1;
    render();
  };

  box.append(name, color, coords, del);
}

function render() {
  q('addTemplate').disabled = config.pages.length >= 10;
  q('clock24h').checked = !!config.clock24h;
  q('showDial').checked = !!config.showDial;
  renderPages();
  renderPalette();
  renderGrid();
  renderInspector();
}

window.addEventListener('pointermove', e => {
  if (!dragState) return;
  const dx = Math.round((e.clientX - dragState.startX) / dragState.cellW);
  const dy = Math.round((e.clientY - dragState.startY) / dragState.cellH);
  const t = dragState.tile;
  if (dragState.mode === 'move') {
    t.x = clamp(dragState.origX + dx, 0, COLS - t.w);
    t.y = clamp(dragState.origY + dy, 0, ROWS - t.h);
  } else {
    t.w = clamp(dragState.origW + dx, 1, COLS - t.x);
    t.h = clamp(dragState.origH + dy, 1, ROWS - t.y);
  }
  renderGrid();
  renderInspector();
});

window.addEventListener('pointerup', () => { dragState = null; });

async function loadTiles() {
  try {
    const res = await fetch('/api/tiles');
    if (res.ok) config = await res.json();
  } catch {}
  activePageIdx = 0;
  selectedIdx = currentPage().tiles.length > 0 ? 0 : -1;
  render();
}

async function saveTiles(nextConfig) {
  const status = q('tilesStatus');
  status.textContent = 'Сохранение…';
  try {
    const res = await fetch('/api/tiles', {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify(nextConfig)
    });
    if (!res.ok) throw new Error();
    config = await res.json();
    render();
    status.textContent = 'Сохранено. Обновится на телефоне через пару секунд.';
  } catch {
    status.textContent = 'Не удалось сохранить настройки.';
  }
}

q('clock24h').onchange = () => { config.clock24h = q('clock24h').checked; };
q('showDial').onchange = () => { config.showDial = q('showDial').checked; };
q('saveTiles').onclick = () => saveTiles(config);
q('addTemplate').onclick = () => {
  const template = TEMPLATES[q('pageTemplate').value];
  addPage(template.name, template.tiles);
};
q('resetTiles').onclick = () => {
  activePageIdx = 0;
  selectedIdx = 0;
  saveTiles(structuredClone(DEFAULTS));
};

function showSettingsSection() {
  const section = location.hash === '#layouts' ? 'layouts' : 'connection';
  for (const id of ['connection', 'layouts']) {
    q(id).hidden = id !== section;
    const link = document.querySelector(`a[href="#${id}"]`);
    if (id === section) link.setAttribute('aria-current', 'page');
    else link.removeAttribute('aria-current');
  }
}

window.addEventListener('hashchange', showSettingsSection);
showSettingsSection();
loadTiles();
