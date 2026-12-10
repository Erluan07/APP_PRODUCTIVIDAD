(async function () {
  const $ = (id) => document.getElementById(id);
  let state = (await chrome.storage.local.get('state')).state || { rules: [], pending: [] };
  state = Core.effective(state, Date.now());
  let rows = state.rules.map((r) => ({ id: r.id, pattern: r.pattern, limitMin: r.limitMin, liveOnly: !!r.liveOnly }));

  function pendingFor(id) { return (state.pending || []).find((p) => p.id === id); }
  function leftText(p) { const h = Math.max(0, (p.applyAt - Date.now()) / 3600e3); return h >= 1 ? Math.ceil(h) + ' h' : Math.ceil(h * 60) + ' min'; }

  function render() {
    const box = $('rules'); box.innerHTML = '';
    rows.forEach((r, i) => {
      const div = document.createElement('div'); div.className = 'rule';
      const name = document.createElement('div'); name.className = 'name'; name.textContent = r.pattern;
      const lim = document.createElement('input'); lim.type = 'number'; lim.min = 0; lim.value = r.limitMin; lim.title = 'minutos al día';
      lim.oninput = () => { r.limitMin = Number(lim.value); };
      const lab = document.createElement('label'); const cb = document.createElement('input'); cb.type = 'checkbox'; cb.checked = r.liveOnly;
      cb.onchange = () => { r.liveOnly = cb.checked; }; lab.append(cb, ' solo directos');
      const del = document.createElement('button'); del.className = 'soft'; del.textContent = 'Quitar'; del.onclick = () => { rows.splice(i, 1); render(); };
      div.append(name, lim, lab, del); box.appendChild(div);
      const p = r.id != null ? pendingFor(r.id) : null;
      if (p) { const w = document.createElement('div'); w.className = 'warn';
        w.textContent = p.kind === 'remove' ? 'Quitar este sitio se aplicará en ' + leftText(p) + '.' : 'Cambio pendiente (' + p.rule.limitMin + ' min' + (p.rule.liveOnly ? ', solo directos' : '') + ') se aplicará en ' + leftText(p) + '.';
        box.appendChild(w); }
    });
    $('none').textContent = rows.length ? '' : 'Aún no hay sitios. Añade alguno abajo.';
  }

  ['twitch.tv', 'kick.com', 'youtube.com', 'tiktok.com', 'instagram.com', 'x.com', 'reddit.com'].forEach((d) => {
    const b = document.createElement('button'); b.className = 'soft'; b.textContent = d;
    b.onclick = () => { $('pat').value = d; $('live').checked = d === 'youtube.com'; };
    $('chips').appendChild(b);
  });
  $('add').onclick = () => {
    const pat = Core.cleanPattern($('pat').value), lim = Number($('lim').value);
    if (!pat || !(lim >= 0) || rows.some((r) => r.pattern === pat)) { $('msg').textContent = 'Escribe un dominio nuevo y un límite en minutos.'; return; }
    rows.push({ id: null, pattern: pat, limitMin: lim, liveOnly: $('live').checked }); $('pat').value = ''; $('msg').textContent = ''; render();
  };
  $('save').onclick = async () => {
    const cur = (await chrome.storage.local.get('state')).state || { rules: [], pending: [] };
    state = Core.propose(Core.effective(cur, Date.now()), rows, Date.now());
    await chrome.storage.local.set({ state });
    rows = state.rules.map((r) => ({ id: r.id, pattern: r.pattern, limitMin: r.limitMin, liveOnly: !!r.liveOnly }));
    chrome.runtime.sendMessage({ type: 'tick' });
    render(); $('msg').textContent = state.pending.length ? 'Guardado. Lo que afloja un límite queda pendiente 24 h (ver avisos amarillos).' : 'Guardado.';
  };
  render();
})();
