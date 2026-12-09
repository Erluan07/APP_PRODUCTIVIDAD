/*
 * Cuenta el tiempo por sitio cada 30 s y bloquea los sitios que pasan su límite diario.
 * Cuenta cuando la pestaña está al frente (y no hay más de 60 s de inactividad) o cuando una pestaña tiene sonido
 * (un directo puesto de fondo también cuenta). Todo se guarda en chrome.storage.local: nada sale del navegador.
 */
importScripts('core.js');

const TICK_SEC = 30;
const MAX_STEP = 45;            // si el navegador estuvo dormido, no se suma más de esto de golpe
const BLOCK_ID_BASE = 1000;

async function readAll() {
  const s = await chrome.storage.local.get(['state', 'usage', 'last', 'history']);
  return { state: s.state || { rules: [], pending: [] }, usage: s.usage, last: s.last || 0, history: s.history || {} };
}

/** ¿La pestaña de YouTube está viendo un directo? */
async function isLiveTab(tab) {
  try {
    const host = new URL(tab.url).hostname;
    if (!Core.hostMatches(host, 'youtube.com')) return false;
    if (/\/live\//.test(tab.url)) return true;
    const r = await chrome.scripting.executeScript({
      target: { tabId: tab.id },
      func: () => {
        const b = document.querySelector('.ytp-live-badge');
        return !!b && getComputedStyle(b).display !== 'none' && b.offsetParent !== null;
      },
    });
    return !!(r && r[0] && r[0].result);
  } catch (e) { return false; }
}

function blockUrl(rule, usedSec) {
  return chrome.runtime.getURL('bloqueado.html') + '?site=' + encodeURIComponent(rule.pattern) +
    '&used=' + Math.round(usedSec / 60) + '&limit=' + rule.limitMin + '&live=' + (rule.liveOnly ? 1 : 0);
}

async function tick() {
  const now = Date.now();
  let { state, usage, last, history } = await readAll();
  state = Core.effective(state, now);
  const ro = Core.rollover(usage, now);
  usage = ro.usage;
  if (ro.finished) {                                   // guarda el día que terminó (últimos 30 días)
    history[ro.finished.day] = { total: ro.finished.total, sites: ro.finished.sites };
    Object.keys(history).sort().slice(0, -30).forEach((k) => delete history[k]);
  }
  const dt = last ? Math.min((now - last) / 1000, MAX_STEP) : 0;

  // Quién cuenta ahora: la pestaña activa de la ventana en foco + las pestañas con sonido.
  const targets = new Map();                           // host -> pestaña
  const add = (tab) => { try { if (tab && tab.url && /^https?:/.test(tab.url)) targets.set(new URL(tab.url).hostname.replace(/^www\./, ''), tab); } catch (e) {} };
  if ((await chrome.idle.queryState(60)) === 'active') {
    try { const w = await chrome.windows.getLastFocused({ populate: true }); if (w && w.focused) add((w.tabs || []).find((t) => t.active)); } catch (e) {}
  }
  (await chrome.tabs.query({ audible: true })).forEach(add);

  if (dt > 0 && targets.size) {
    usage.total += dt;
    for (const [host, tab] of targets) Core.addUsage(usage, state.rules, host, dt, await isLiveTab(tab));
  }
  await chrome.storage.local.set({ state, usage, last: now, history });
  await enforce(state, usage);
}

/** Bloquea lo que pasó su límite: reglas de navegación para el resto del día y redirige las pestañas ya abiertas. */
async function enforce(state, usage) {
  usage = Core.rollover(usage, Date.now()).usage;      // si ya es otro día, el uso de ayer no cuenta (aunque el tick aún no haya corrido)
  const exceeded = Core.evaluate(state.rules, usage).filter((e) => e.exceeded);
  const dnr = exceeded.filter((e) => !e.rule.liveOnly).map((e) => ({
    id: BLOCK_ID_BASE + e.rule.id, priority: 1,
    action: { type: 'redirect', redirect: { extensionPath: '/bloqueado.html?site=' + encodeURIComponent(e.rule.pattern) + '&used=' + Math.round(e.usedSec / 60) + '&limit=' + e.rule.limitMin + '&live=0' } },
    condition: { urlFilter: '||' + e.rule.pattern + '^', resourceTypes: ['main_frame'] },
  }));
  const old = (await chrome.declarativeNetRequest.getDynamicRules()).map((r) => r.id);
  await chrome.declarativeNetRequest.updateDynamicRules({ removeRuleIds: old, addRules: dnr });
  if (!exceeded.length) return;

  const tabs = await chrome.tabs.query({});
  for (const tab of tabs) {
    if (!tab.url || !/^https?:/.test(tab.url)) continue;
    const host = new URL(tab.url).hostname;
    for (const e of exceeded) {
      if (!Core.hostMatches(host, e.rule.pattern)) continue;
      if (e.rule.liveOnly && !(await isLiveTab(tab))) continue;     // "solo directos": el resto del sitio queda libre
      await chrome.tabs.update(tab.id, { url: blockUrl(e.rule, e.usedSec) });
      break;
    }
  }
}

chrome.alarms.create('tick', { periodInMinutes: TICK_SEC / 60 });
chrome.alarms.onAlarm.addListener((a) => { if (a.name === 'tick') tick(); });
chrome.runtime.onStartup.addListener(tick);
chrome.runtime.onInstalled.addListener(tick);
// Al navegar o cambiar de pestaña se vuelve a comprobar al instante (sin sumar tiempo: eso lo hace el tick).
chrome.tabs.onUpdated.addListener((id, info) => { if (info.status === 'complete') readAll().then(({ state, usage }) => usage && enforce(Core.effective(state, Date.now()), usage)); });
chrome.runtime.onMessage.addListener((m) => { if (m && m.type === 'tick') tick(); });
