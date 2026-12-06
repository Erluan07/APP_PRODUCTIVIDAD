// Pruebas de la lógica del limitador: node tools/tiempo-pc/test.mjs
import { createRequire } from 'node:module';
import assert from 'node:assert/strict';
const C = createRequire(import.meta.url)('./core.js');

// Coincidencia de dominios
assert.equal(C.hostMatches('www.twitch.tv', 'twitch.tv'), true);
assert.equal(C.hostMatches('clips.twitch.tv', 'https://www.twitch.tv/directory'), true);
assert.equal(C.hostMatches('nottwitch.tv', 'twitch.tv'), false);
assert.equal(C.hostMatches('twitch.tv.evil.com', 'twitch.tv'), false);
assert.equal(C.cleanPattern('  HTTPS://www.Kick.com/algo?x=1 '), 'kick.com');

// Uso por día, directos y reglas
const day = (d, h = 12) => new Date(2026, 11, d, h).getTime();
let u = C.emptyUsage(day(6));
const rules = [{ id: 1, pattern: 'twitch.tv', limitMin: 60, liveOnly: false }, { id: 2, pattern: 'youtube.com', limitMin: 30, liveOnly: true }];
C.addUsage(u, rules, 'www.twitch.tv', 1800, true);
C.addUsage(u, rules, 'www.youtube.com', 600, false);     // YouTube normal: no cuenta
C.addUsage(u, rules, 'www.youtube.com', 900, true);      // directo de YouTube: sí
let ev = C.evaluate(rules, u);
assert.equal(ev[0].usedSec, 1800); assert.equal(ev[0].exceeded, false);
assert.equal(ev[1].usedSec, 900); assert.equal(ev[1].exceeded, false);
C.addUsage(u, rules, 'twitch.tv', 1800, false);
assert.equal(C.evaluate(rules, u)[0].exceeded, true);    // 60 min cumplidos

// Cambio de día
const r1 = C.rollover(u, day(6, 23));
assert.equal(r1.finished, null);
const r2 = C.rollover(u, day(7, 0));
assert.equal(r2.usage.total, 0); assert.equal(r2.finished.day, C.dayKey(day(6)));

// Cambios con espera de 24 h
const HOUR = 3600e3, now = day(6);
let st = { rules: [], pending: [] };
st = C.propose(st, [{ id: null, pattern: 'twitch.tv', limitMin: 60 }], now);
assert.equal(st.rules.length, 1); assert.equal(st.rules[0].id, 1);                 // nueva: al instante
st = C.propose(st, [{ id: 1, pattern: 'twitch.tv', limitMin: 30 }], now);
assert.equal(st.rules[0].limitMin, 30); assert.equal(st.pending.length, 0);        // apretar: al instante
st = C.propose(st, [{ id: 1, pattern: 'twitch.tv', limitMin: 120 }], now);
assert.equal(st.rules[0].limitMin, 30);                                              // aflojar: NO al instante
assert.equal(st.pending.length, 1); assert.equal(st.pending[0].applyAt, now + 24 * HOUR);
assert.equal(C.effective(st, now + 23 * HOUR).rules[0].limitMin, 30);               // a las 23 h todavía no
assert.equal(C.effective(st, now + 25 * HOUR).rules[0].limitMin, 120);              // a las 25 h sí
st = C.propose(st, [{ id: 1, pattern: 'twitch.tv', limitMin: 30 }], now + HOUR);
assert.equal(st.pending.length, 0);                                                  // volver atrás cancela lo pendiente
st = C.propose(st, [], now);
assert.equal(st.rules.length, 1); assert.equal(st.pending[0].kind, 'remove');        // quitar la regla: espera
assert.equal(C.effective(st, now + 25 * HOUR).rules.length, 0);
st = C.propose({ rules: [{ id: 1, pattern: 'youtube.com', limitMin: 30, liveOnly: false }], pending: [] },
  [{ id: 1, pattern: 'youtube.com', limitMin: 30, liveOnly: true }], now);
assert.equal(st.pending.length, 1);                                                  // "solo directos" afloja: espera
assert.equal(C.propose({ rules: [{ id: 1, pattern: 'a.com', limitMin: 30 }], pending: [] },
  [{ id: 1, pattern: 'a.com', limitMin: 30 }, { id: null, pattern: 'A.com', limitMin: 5 }], now).rules.length, 1);   // duplicado: no se añade
assert.equal(C.fmtMin(3 * 3600 + 5 * 60 + 9), '3 h 05 min');
console.log('OK: pruebas del limitador de tiempo pasadas');
