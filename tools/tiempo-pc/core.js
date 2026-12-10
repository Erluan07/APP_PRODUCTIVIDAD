/*
 * Lógica pura del limitador de tiempo (sin APIs del navegador): se prueba en test.mjs y la usan background.js y options.js.
 * Estado: { rules: [{id, pattern, limitMin, liveOnly}], pending: [{id, kind: 'remove'|'set', rule?, applyAt}] }
 * Uso del día: { day: 'AAAA-MM-DD', total: seg, sites: {host: seg}, rules: {id: seg} }
 */
(function (root) {
  'use strict';

  var COOLDOWN_MS = 24 * 3600 * 1000;   // aflojar una regla tarda 24 h en aplicarse

  function cleanPattern(p) {
    return String(p || '').trim().toLowerCase().replace(/^[a-z]+:\/\//, '').replace(/^www\./, '').replace(/[\/?#].*$/, '');
  }

  function hostMatches(host, pattern) {
    host = String(host || '').toLowerCase().replace(/^www\./, '');
    pattern = cleanPattern(pattern);
    return pattern !== '' && (host === pattern || host.endsWith('.' + pattern));
  }

  function pad(n) { return (n < 10 ? '0' : '') + n; }
  function dayKey(ts) { var d = new Date(ts); return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate()); }
  function emptyUsage(ts) { return { day: dayKey(ts), total: 0, sites: {}, rules: {} }; }

  /** Si cambió el día, devuelve {usage: uso nuevo, finished: uso del día anterior (o null)}. */
  function rollover(usage, now) {
    if (!usage || usage.day !== dayKey(now)) return { usage: emptyUsage(now), finished: usage && usage.day ? usage : null };
    return { usage: usage, finished: null };
  }

  /** Suma [seconds] de uso en [host]. [live]: ese tiempo es de un directo. Una regla "solo directos" solo cuenta si [live]. */
  function addUsage(usage, rules, host, seconds, live) {
    usage.sites[host] = (usage.sites[host] || 0) + seconds;
    rules.forEach(function (r) {
      if (hostMatches(host, r.pattern) && (!r.liveOnly || live)) usage.rules[r.id] = (usage.rules[r.id] || 0) + seconds;
    });
  }

  /** Reglas con su uso: [{rule, usedSec, limitSec, exceeded}]. */
  function evaluate(rules, usage) {
    return rules.map(function (r) {
      var used = usage.rules[r.id] || 0, limit = r.limitMin * 60;
      return { rule: r, usedSec: used, limitSec: limit, exceeded: used >= limit };
    });
  }

  function nextId(rules, pending) {
    var max = 0;
    rules.concat((pending || []).map(function (p) { return p.rule || { id: 0 }; })).forEach(function (r) { if (r.id > max) max = r.id; });
    return max + 1;
  }

  /** ¿Cambiar [cur] por [neu] la afloja (permite más tiempo)? Apretar se aplica al instante; aflojar espera 24 h. */
  function loosens(cur, neu) {
    return neu.limitMin > cur.limitMin || (!cur.liveOnly && !!neu.liveOnly);
  }

  /**
   * Aplica el cambio que pide el usuario. Reglas nuevas y cambios que aprietan: al instante.
   * Subir un límite, pasar a "solo directos" o quitar una regla: quedan pendientes [cooldownMs].
   * Volver al valor actual cancela el cambio pendiente. El patrón de una regla existente no se edita.
   */
  function propose(state, desired, now, cooldownMs) {
    cooldownMs = cooldownMs == null ? COOLDOWN_MS : cooldownMs;
    var rules = state.rules.map(function (r) { return Object.assign({}, r); });
    var pending = (state.pending || []).slice();
    var byId = {}; rules.forEach(function (r) { byId[r.id] = r; });
    var desiredIds = {};

    desired.forEach(function (d) {
      var limit = Number(d.limitMin);
      if (!(limit >= 0)) return;
      var cur = d.id != null ? byId[d.id] : null;
      if (!cur) {                                     // regla nueva: al instante
        var pat = cleanPattern(d.pattern);
        if (!pat || rules.some(function (r) { return r.pattern === pat; })) return;
        var nr = { id: nextId(rules, pending), pattern: pat, limitMin: limit, liveOnly: !!d.liveOnly };
        rules.push(nr); byId[nr.id] = nr; desiredIds[nr.id] = true;
        return;
      }
      desiredIds[cur.id] = true;
      var neu = { id: cur.id, pattern: cur.pattern, limitMin: limit, liveOnly: !!d.liveOnly };
      pending = pending.filter(function (p) { return !(p.id === cur.id); });      // lo que pidas ahora reemplaza lo pendiente
      if (neu.limitMin === cur.limitMin && neu.liveOnly === cur.liveOnly) return;  // igual que hoy: nada
      if (loosens(cur, neu)) pending.push({ id: cur.id, kind: 'set', rule: neu, applyAt: now + cooldownMs });
      else { cur.limitMin = neu.limitMin; cur.liveOnly = neu.liveOnly; }
    });

    rules.forEach(function (r) {                       // las que ya no están en la lista: quitarlas espera
      if (!desiredIds[r.id] && !pending.some(function (p) { return p.id === r.id && p.kind === 'remove'; })) {
        pending = pending.filter(function (p) { return p.id !== r.id; });
        pending.push({ id: r.id, kind: 'remove', applyAt: now + cooldownMs });
      }
    });
    return { rules: rules, pending: pending };
  }

  /** Aplica los cambios pendientes que ya vencieron. */
  function effective(state, now) {
    var rules = state.rules.map(function (r) { return Object.assign({}, r); });
    var pending = [];
    (state.pending || []).forEach(function (p) {
      if (p.applyAt > now) { pending.push(p); return; }
      var i = rules.findIndex(function (r) { return r.id === p.id; });
      if (i < 0) return;
      if (p.kind === 'remove') rules.splice(i, 1); else rules[i] = Object.assign({}, p.rule);
    });
    return { rules: rules, pending: pending };
  }

  function fmtMin(sec) {
    var m = Math.floor(sec / 60), h = Math.floor(m / 60);
    return h > 0 ? h + ' h ' + pad(m % 60) + ' min' : m + ' min';
  }

  var api = { COOLDOWN_MS: COOLDOWN_MS, cleanPattern: cleanPattern, hostMatches: hostMatches, dayKey: dayKey, emptyUsage: emptyUsage,
              rollover: rollover, addUsage: addUsage, evaluate: evaluate, propose: propose, effective: effective, loosens: loosens, fmtMin: fmtMin };
  if (typeof module !== 'undefined' && module.exports) module.exports = api; else root.Core = api;
})(typeof self !== 'undefined' ? self : this);
