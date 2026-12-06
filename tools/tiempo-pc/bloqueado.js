(function () {
  const q = new URLSearchParams(location.search);
  const site = q.get('site') || 'este sitio', used = q.get('used') || '?', limit = q.get('limit') || '?', live = q.get('live') === '1';
  document.getElementById('used').textContent = used + ' / ' + limit + ' min';
  document.getElementById('what').textContent = site + (live ? ' (directos)' : '') + ' queda bloqueado hasta mañana.';
  const midnight = new Date(); midnight.setHours(24, 0, 0, 0);
  const left = Math.max(0, midnight - Date.now()) / 60000;
  document.getElementById('reset').textContent = 'Se desbloquea en ' + Math.floor(left / 60) + ' h ' + Math.round(left % 60) + ' min (a las 00:00).';
})();
