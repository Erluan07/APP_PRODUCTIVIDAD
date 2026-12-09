(function () {
  const q = new URLSearchParams(location.search);
  const site = q.get('site') || 'este sitio', used = q.get('used') || '?', limit = q.get('limit') || '?', live = q.get('live') === '1';
  document.getElementById('used').textContent = used + ' / ' + limit + ' min';
  document.getElementById('what').textContent = site + (live ? ' (directos)' : '') + ' queda bloqueado hasta mañana.';
  const midnight = new Date(); midnight.setHours(24, 0, 0, 0);
  const left = Math.max(0, midnight - Date.now()) / 60000;
  document.getElementById('reset').textContent = 'Se desbloquea en ' + Math.floor(left / 60) + ' h ' + Math.round(left % 60) + ' min (a las 00:00).';
  // Si la pantalla se quedó abierta y ya es otro día (o el límite ya no se supera), vuelve sola al sitio.
  async function recheck() {
    try {
      const st = await chrome.storage.local.get(['state', 'usage']);
      const usage = Core.rollover(st.usage, Date.now()).usage;
      const rule = ((st.state && st.state.rules) || []).find((r) => r.pattern === q.get('site'));
      const still = rule && Core.evaluate([rule], usage).some((e) => e.exceeded);
      if (!still) location.replace('https://' + (q.get('site') || ''));
    } catch (e) {}
  }
  setInterval(recheck, 15000);
  setTimeout(recheck, Math.max(1000, midnight - Date.now() + 1500));
})();
