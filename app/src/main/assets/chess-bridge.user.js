(() => {
  if (window.__chessBridgeLoaded) return;
  window.__chessBridgeLoaded = true;

  const panel = document.createElement('div');
  panel.id = 'chessbridge-badge';
  panel.textContent = 'ChessBridge OK';
  panel.style.cssText = 'position:fixed;top:8px;left:8px;z-index:99999;background:#111;color:#fff;padding:4px 8px;border-radius:6px;font:12px sans-serif;';
  document.body.appendChild(panel);
})();
