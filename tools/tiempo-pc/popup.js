(async function () {
  const s = await chrome.storage.local.get(['state', 'usage', 'history']);
  const state = Core.effective(s.state || { rules: [], pending: [] }, Date.now());
  const usage = Core.rollover(s.usage, Date.now()).usage;
  const hist = s.history || {};
  document.getElementById('total').textContent = Core.fmtMin(usage.total);

  const rules = document.getElementById('rules');
  Core.evaluate(state.rules, usage).forEach((e) => {
    const row = document.createElement('div'); row.className = 'row';
    const pct = e.limitSec ? Math.min(100, Math.round(e.usedSec / e.limitSec * 100)) : 100;
    row.innerHTML = '<div class="head"><span></span><span class="muted"></span></div><div class="bar"><i></i></div>';
    row.querySelector('span').textContent = e.rule.pattern + (e.rule.liveOnly ? ' (directos)' : '');
    row.querySelector('.muted').textContent = Core.fmtMin(e.usedSec) + ' / ' + Core.fmtMin(e.limitSec) + (e.exceeded ? ' · bloqueado' : '');
    row.querySelector('.bar').className = 'bar' + (e.exceeded ? ' over' : '');
    row.querySelector('i').style.width = pct + '%';
    rules.appendChild(row);
  });
  if (!state.rules.length) rules.innerHTML = '<div class="muted">Aún no tienes límites. Añádelos en “Cambiar límites”.</div>';

  const sites = document.getElementById('sites');
  Object.entries(usage.sites).sort((a, b) => b[1] - a[1]).slice(0, 8).forEach(([h, sec]) => {
    const d = document.createElement('div'); d.className = 'head';
    d.innerHTML = '<span></span><span class="muted"></span>'; d.children[0].textContent = h; d.children[1].textContent = Core.fmtMin(sec);
    sites.appendChild(d);
  });
  const y = Object.keys(hist).sort().pop();
  if (y) document.getElementById('yday').textContent = 'Último día guardado (' + y + '): ' + Core.fmtMin(hist[y].total);
  document.getElementById('opts').onclick = () => chrome.runtime.openOptionsPage();
})();
