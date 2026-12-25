(() => {
  if (window.__chessBridgeLoaded) return;
  window.__chessBridgeLoaded = true;

  const STOCKFISH_URL = 'https://appassets.androidplatform.net/assets/stockfish.js';

  const state = {
    enabled: true,
    depth: 12,
    engineReady: false,
    lastFen: '',
    lines: {}
  };

  // --- Подвижная панель управления ---
  const panel = document.createElement('div');
  panel.id = 'cb-panel';
  panel.style.cssText = [
    'position:fixed',
    'top:10px',
    'left:10px',
    'z-index:99999',
    'background:rgba(15,18,22,0.92)',
    'color:#f3f6f9',
    'border:1px solid rgba(255,255,255,0.18)',
    'border-radius:10px',
    'padding:8px 10px',
    'font:12px/1.35 system-ui,-apple-system,sans-serif',
    'box-shadow:0 6px 20px rgba(0,0,0,0.4)',
    'min-width:176px',
    'touch-action:none',
    'user-select:none'
  ].join(';');

  panel.innerHTML = `
    <div id="cb-header" style="display:flex;align-items:center;justify-content:space-between;gap:8px;cursor:move;">
      <strong style="font-size:12px;">☰ Stockfish CB</strong>
      <span id="cb-status" style="font-size:11px;color:#9ecbff;">init...</span>
      <button id="cb-toggle-view" type="button" style="background:#262d36;color:#fff;border:0;border-radius:5px;padding:1px 6px;font-size:11px;">—</button>
    </div>
    <div id="cb-body" style="margin-top:7px;display:flex;flex-direction:column;gap:6px;">
      <div style="display:flex;gap:6px;align-items:center;justify-content:space-between;">
        <span style="color:#b8c2cc;">Ходы:</span>
        <span id="cb-moves" style="font-family:monospace;font-weight:600;">—</span>
      </div>
      <div style="display:flex;gap:6px;align-items:center;justify-content:space-between;">
        <label for="cb-depth" style="color:#b8c2cc;">Depth:</label>
        <select id="cb-depth" style="background:#222831;color:#fff;border:1px solid #3a4452;border-radius:5px;padding:2px 5px;font-size:11px;">
          <option value="8">8</option>
          <option value="10">10</option>
          <option value="12" selected>12</option>
          <option value="15">15</option>
          <option value="18">18</option>
        </select>
      </div>
      <div style="display:flex;gap:6px;">
        <button id="cb-enable" type="button" style="flex:1;background:#1e90ff;color:#fff;border:0;border-radius:6px;padding:5px 7px;font-size:11px;font-weight:600;">ON</button>
        <button id="cb-recalc" type="button" style="background:#2b333e;color:#fff;border:0;border-radius:6px;padding:5px 7px;font-size:11px;">↻</button>
      </div>
    </div>
  `;
  document.body.appendChild(panel);

  const headerEl = panel.querySelector('#cb-header');
  const statusEl = panel.querySelector('#cb-status');
  const movesEl = panel.querySelector('#cb-moves');
  const bodyEl = panel.querySelector('#cb-body');
  const toggleViewBtn = panel.querySelector('#cb-toggle-view');
  const depthSelect = panel.querySelector('#cb-depth');
  const enableBtn = panel.querySelector('#cb-enable');
  const recalcBtn = panel.querySelector('#cb-recalc');

  // --- Перетаскивание панели (палец + мышь) ---
  let dragOffsetX = 0;
  let dragOffsetY = 0;
  let dragging = false;

  const startDrag = (clientX, clientY) => {
    const rect = panel.getBoundingClientRect();
    dragging = true;
    dragOffsetX = clientX - rect.left;
    dragOffsetY = clientY - rect.top;
  };

  const moveDrag = (clientX, clientY) => {
    if (!dragging) return;
    const x = Math.max(4, Math.min(window.innerWidth - panel.offsetWidth - 4, clientX - dragOffsetX));
    const y = Math.max(4, Math.min(window.innerHeight - panel.offsetHeight - 4, clientY - dragOffsetY));
    panel.style.left = `${x}px`;
    panel.style.top = `${y}px`;
  };

  const endDrag = () => { dragging = false; };

  headerEl.addEventListener('touchstart', (e) => {
    if (e.target === toggleViewBtn) return;
    const t = e.touches[0];
    startDrag(t.clientX, t.clientY);
  }, { passive: true });
  window.addEventListener('touchmove', (e) => {
    if (!dragging) return;
    const t = e.touches[0];
    moveDrag(t.clientX, t.clientY);
  }, { passive: true });
  window.addEventListener('touchend', endDrag);

  headerEl.addEventListener('mousedown', (e) => {
    if (e.target === toggleViewBtn) return;
    startDrag(e.clientX, e.clientY);
  });
  window.addEventListener('mousemove', (e) => moveDrag(e.clientX, e.clientY));
  window.addEventListener('mouseup', endDrag);

  toggleViewBtn.addEventListener('click', (e) => {
    e.stopPropagation();
    const hidden = bodyEl.style.display === 'none';
    bodyEl.style.display = hidden ? 'flex' : 'none';
    toggleViewBtn.textContent = hidden ? '—' : '+';
  });

  depthSelect.addEventListener('change', () => {
    state.depth = parseInt(depthSelect.value, 10) || 12;
    state.lastFen = '';
  });

  enableBtn.addEventListener('click', () => {
    state.enabled = !state.enabled;
    enableBtn.textContent = state.enabled ? 'ON' : 'OFF';
    enableBtn.style.background = state.enabled ? '#1e90ff' : '#4a525d';
    const board = getBoard();
    if (!state.enabled) {
      if (engine) engine.postMessage('stop');
      if (board) clearArrows(board);
      statusEl.textContent = 'paused';
    } else {
      state.lastFen = '';
      statusEl.textContent = state.engineReady ? 'ready' : 'load sf...';
    }
  });

  recalcBtn.addEventListener('click', () => {
    state.lastFen = '';
  });

  // --- Разбор доски и хода ---
  function getBoard() {
    return document.querySelector('wc-chess-board, chess-board, .board');
  }

  function isFlipped(board) {
    return board.classList.contains('flipped');
  }

  function getPlayerColor(board) {
    return isFlipped(board) ? 'b' : 'w';
  }

  function detectTurn(board) {
    const highlights = Array.from(board.querySelectorAll('.highlight'));
    const pieces = Array.from(board.querySelectorAll('.piece'));
    if (highlights.length >= 2) {
      for (const h of highlights) {
        const sqCls = Array.from(h.classList).find((c) => /^square-[1-8][1-8]$/.test(c));
        if (!sqCls) continue;
        const p = pieces.find((el) => el.classList.contains(sqCls));
        if (p) {
          const isWhite = Array.from(p.classList).some((c) => /^w[pnbrqk]$/.test(c));
          return isWhite ? 'b' : 'w';
        }
      }
    }
    return 'w';
  }

  function parseFenFromBoard(board) {
    const pieces = board.querySelectorAll('.piece');
    if (!pieces.length) return null;

    const grid = Array.from({ length: 8 }, () => Array(8).fill(''));
    const pieceMap = {
      wp: 'P', wn: 'N', wb: 'B', wr: 'R', wq: 'Q', wk: 'K',
      bp: 'p', bn: 'n', bb: 'b', br: 'r', bq: 'q', bk: 'k'
    };

    pieces.forEach((el) => {
      const cls = Array.from(el.classList);
      const pCls = cls.find((c) => pieceMap[c]);
      const sqCls = cls.find((c) => /^square-[1-8][1-8]$/.test(c));
      if (!pCls || !sqCls) return;
      const file = parseInt(sqCls[7], 10) - 1;
      const rank = parseInt(sqCls[8], 10) - 1;
      grid[7 - rank][file] = pieceMap[pCls];
    });

    const rows = grid.map((row) => {
      let s = '';
      let empty = 0;
      row.forEach((cell) => {
        if (!cell) empty++;
        else {
          if (empty) { s += empty; empty = 0; }
          s += cell;
        }
      });
      if (empty) s += empty;
      return s;
    });

    return `${rows.join('/')} ${detectTurn(board)} - - 0 1`;
  }

  // --- Стрелки: синяя = #1, зелёная = #2 ---
  function sqToCoords(sq, flipped) {
    const file = sq.charCodeAt(0) - 97;
    const rank = parseInt(sq[1], 10) - 1;
    const x = flipped ? 7 - file : file;
    const y = flipped ? rank : 7 - rank;
    return [x * 12.5 + 6.25, y * 12.5 + 6.25];
  }

  function clearArrows(board) {
    const old = board.querySelector('#cb-arrows-svg');
    if (old) old.remove();
  }

  function drawArrows(board, move1, move2) {
    clearArrows(board);
    if (!move1 && !move2) return;

    const flipped = isFlipped(board);
    const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
    svg.id = 'cb-arrows-svg';
    svg.setAttribute('viewBox', '0 0 100 100');
    svg.style.cssText = 'position:absolute;top:0;left:0;width:100%;height:100%;pointer-events:none;z-index:50;';

    const defs = document.createElementNS('http://www.w3.org/2000/svg', 'defs');
    const makeMarker = (id, color) => {
      const m = document.createElementNS('http://www.w3.org/2000/svg', 'marker');
      m.setAttribute('id', id);
      m.setAttribute('markerWidth', '4');
      m.setAttribute('markerHeight', '4');
      m.setAttribute('refX', '2.6');
      m.setAttribute('refY', '2');
      m.setAttribute('orient', 'auto');
      const p = document.createElementNS('http://www.w3.org/2000/svg', 'path');
      p.setAttribute('d', 'M0,0 L4,2 L0,4 Z');
      p.setAttribute('fill', color);
      m.appendChild(p);
      return m;
    };
    defs.appendChild(makeMarker('cb-arrow-blue', '#1e90ff'));
    defs.appendChild(makeMarker('cb-arrow-green', '#2ecc71'));
    svg.appendChild(defs);

    const addLine = (uci, color, markerId) => {
      if (!uci || uci.length < 4) return;
      const [x1, y1] = sqToCoords(uci.slice(0, 2), flipped);
      const [x2, y2] = sqToCoords(uci.slice(2, 4), flipped);
      const line = document.createElementNS('http://www.w3.org/2000/svg', 'line');
      line.setAttribute('x1', x1);
      line.setAttribute('y1', y1);
      line.setAttribute('x2', x2);
      line.setAttribute('y2', y2);
      line.setAttribute('stroke', color);
      line.setAttribute('stroke-width', '2.2');
      line.setAttribute('stroke-linecap', 'round');
      line.setAttribute('stroke-opacity', '0.9');
      line.setAttribute('marker-end', `url(#${markerId})`);
      svg.appendChild(line);
    };

    if (move2) addLine(move2, '#2ecc71', 'cb-arrow-green');
    if (move1) addLine(move1, '#1e90ff', 'cb-arrow-blue');
    board.appendChild(svg);
  }

  // --- Stockfish Worker через Blob ---
  let engine = null;

  async function initEngine() {
    statusEl.textContent = 'load sf...';
    try {
      let code = '';
      let wasmBase64 = '';
      if (window.ChessBridgeNative && typeof window.ChessBridgeNative.getStockfishJs === 'function') {
        code = window.ChessBridgeNative.getStockfishJs() || '';
        if (typeof window.ChessBridgeNative.getStockfishWasmBase64 === 'function') {
          wasmBase64 = window.ChessBridgeNative.getStockfishWasmBase64() || '';
        }
      }
      if (!code) {
        const res = await fetch(STOCKFISH_URL, { cache: 'no-store' });
        if (!res.ok) { statusEl.textContent = 'sf ' + res.status; return; }
        code = await res.text();
      }
      const wasmUrl = 'https://appassets.androidplatform.net/assets/stockfish.wasm';
      const shim = wasmBase64
        ? `const raw = atob('${wasmBase64}'); const bytes = new Uint8Array(raw.length); for (let i = 0; i < raw.length; i++) bytes[i] = raw.charCodeAt(i); self.Module = self.Module || {}; self.Module.wasmBinary = bytes.buffer;\n`
        : `self.Module = self.Module || {}; self.Module.locateFile = function(path){ return path.endsWith('.wasm') ? '${wasmUrl}' : path; };\n`;
      const blob = new Blob([shim + code], { type: 'application/javascript' });
      const blobUrl = URL.createObjectURL(blob);
      engine = new Worker(blobUrl);
      setTimeout(() => {
        if (!state.engineReady && statusEl.textContent === 'load sf...') statusEl.textContent = 'sf timeout';
      }, 6000);
      engine.onmessage = (e) => {
        const line = String(e.data || '');
        if (line === 'uciok') {
          engine.postMessage('setoption name MultiPV value 2');
          engine.postMessage('isready');
        } else if (line === 'readyok') {
          state.engineReady = true;
          if (state.enabled) statusEl.textContent = 'ready';
        } else if (line.startsWith('info ') && line.includes(' pv ')) {
          const pvMatch = line.match(/multipv (\d+)/);
          const moveMatch = line.match(/ pv ([a-h][1-8][a-h][1-8][qrbn]?)/);
          if (pvMatch && moveMatch) {
            state.lines[pvMatch[1]] = moveMatch[1];
            const m1 = state.lines['1'] || '';
            const m2 = state.lines['2'] || '';
            movesEl.textContent = `${m1 || '—'} / ${m2 || '—'}`;
            const board = getBoard();
            if (board && state.enabled) drawArrows(board, m1, m2);
          }
        } else if (line.startsWith('bestmove ')) {
          if (state.enabled) statusEl.textContent = 'done';
        }
      };
      engine.onerror = () => { statusEl.textContent = 'worker err'; };
      engine.postMessage('uci');
    } catch (err) {
      statusEl.textContent = 'err: ' + (err && err.name ? err.name : 'bridge');
    }
  }
  initEngine();

  setInterval(() => {
    if (!state.enabled || !state.engineReady) return;
    const board = getBoard();
    if (!board) return;

    const myColor = getPlayerColor(board);
    const fen = parseFenFromBoard(board);
    if (!fen) return;

    const turn = fen.split(' ')[1];
    if (turn !== myColor) {
      clearArrows(board);
      movesEl.textContent = '— / —';
      statusEl.textContent = 'wait turn';
      return;
    }

    if (fen !== state.lastFen) {
      state.lastFen = fen;
      state.lines = {};
      clearArrows(board);
      statusEl.textContent = 'calc...';
      engine.postMessage('stop');
      engine.postMessage(`position fen ${fen}`);
      engine.postMessage(`go depth ${state.depth}`);
    }
  }, 500);
})();
