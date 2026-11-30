// Interfaz de la app de PC: pantallas, barra del reproductor, "Reproduciendo" con letra, menús y diálogos
import { state, set, subscribe, current, prefs, esc, fmt, toast, SOURCES, SOURCE_ORDER, interleave, myPlaylists, LIKES, playLog } from './store.js';
import { spotify, youtube, soundcloud } from './services.js';
import * as P from './player.js';
import * as D from './discord.js';
import * as AV from './avatars.js';
import * as C from './controller.js';
import { look, saveLook, resetLook, applyLook, GRADIENTS, SWATCHES, EFFECTS, setPhotoFile, setPhotoUrl, hsvToHex, hexA } from './look.js';

const desk = window.mimusica || null;
// ¿El motor puede descifrar el audio protegido de Spotify? (Widevine)
let widevine = null;
(async () => {
  await null;
  try {
    if (!navigator.requestMediaKeySystemAccess) throw new Error('este motor no tiene DRM');
    const acc = await navigator.requestMediaKeySystemAccess('com.widevine.alpha', [{ initDataTypes: ['cenc'], audioCapabilities: [{ contentType: 'audio/mp4; codecs="mp4a.40.2"' }] }]);
    await acc.createMediaKeys();
    widevine = true;
  } catch (e) {
    let extra = '';
    try { const w = desk?.widevine?.(); if (w) extra = ' · ' + (w.error || JSON.stringify(w.status)); } catch {}
    widevine = 'no disponible (' + (e.message || e.name) + ')' + extra;
  }
  settingsVersion++; set({});
})();
const $ = (s, r = document) => r.querySelector(s);
const $$ = (s, r = document) => [...r.querySelectorAll(s)];

// ---------- íconos ----------
const svg = (d) => `<svg viewBox="0 0 24 24"><path d="${d}"/></svg>`;
const I = {
  play: svg('M8 5v14l11-7z'), pause: svg('M6 19h4V5H6v14zm8-14v14h4V5h-4z'),
  next: svg('M6 18l8.5-6L6 6v12zM16 6v12h2V6h-2z'), prev: svg('M6 6h2v12H6zm3.5 6l8.5 6V6z'),
  shuffle: svg('M10.59 9.17L5.41 4 4 5.41l5.17 5.17 1.42-1.41zM14.5 4l2.04 2.04L4 18.59 5.41 20 17.96 7.46 20 9.5V4h-5.5zm.33 9.41l-1.41 1.41 3.13 3.13L14.5 20H20v-5.5l-2.04 2.04-3.13-3.13z'),
  repeat: svg('M7 7h10v3l4-4-4-4v3H5v6h2V7zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2v4z'),
  repeat1: svg('M7 7h10v3l4-4-4-4v3H5v6h2V7zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2v4zm-4-2V9h-1l-2 1v1h1.5v4H13z'),
  lyrics: svg('M4 4h12v2H4zm0 4h12v2H4zm0 4h8v2H4zm14.5-2a3.5 3.5 0 0 0-1.5 6.66V20h3v-1.5h-1.5v-1.84A3.5 3.5 0 0 0 18.5 10z'),
  queue: svg('M15 6H3v2h12V6zm0 4H3v2h12v-2zM3 16h8v-2H3v2zM17 6v8.18A3 3 0 1 0 19 17V8h3V6h-5z'),
  vol: svg('M3 9v6h4l5 5V4L7 9H3zm13.5 3A4.5 4.5 0 0 0 14 8v8a4.47 4.47 0 0 0 2.5-4zM14 3.23v2.06a7 7 0 0 1 0 13.42v2.06A9 9 0 0 0 14 3.23z'),
  mute: svg('M16.5 12A4.5 4.5 0 0 0 14 8v2.18l2.45 2.45c.03-.2.05-.41.05-.63zm2.5 0c0 .94-.2 1.82-.54 2.64l1.51 1.51A8.8 8.8 0 0 0 21 12a9 9 0 0 0-7-8.77v2.06A7 7 0 0 1 19 12zM4.27 3L3 4.27 7.73 9H3v6h4l5 5v-6.73l4.25 4.25c-.67.52-1.42.93-2.25 1.18v2.06a9 9 0 0 0 3.69-1.81L19.73 21 21 19.73l-9-9L4.27 3zM12 4L9.91 6.09 12 8.18V4z'),
  expand: svg('M7 14H5v5h5v-2H7v-3zm-2-4h2V7h3V5H5v5zm12 7h-3v2h5v-5h-2v3zM14 5v2h3v3h2V5h-5z'),
  down: svg('M7.41 8.59L12 13.17l4.59-4.58L18 10l-6 6-6-6 1.41-1.41z'),
  add: svg('M13 7h-2v4H7v2h4v4h2v-4h4v-2h-4V7zm-1-5C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 18c-4.41 0-8-3.59-8-8s3.59-8 8-8 8 3.59 8 8-3.59 8-8 8z'),
  more: svg('M12 8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z'),
  inf: svg('M18.6 6.62c-1.44 0-2.8.56-3.77 1.53L7.8 14.39c-.64.64-1.49.99-2.4.99-1.87 0-3.39-1.51-3.39-3.38S3.53 8.62 5.4 8.62c.91 0 1.76.35 2.44 1.03l1.13 1 1.51-1.34L9.22 8.2A5.37 5.37 0 0 0 5.4 6.62C2.42 6.62 0 9.04 0 12s2.42 5.38 5.4 5.38c1.44 0 2.8-.56 3.77-1.53l7.03-6.24c.64-.64 1.49-.99 2.4-.99 1.87 0 3.39 1.51 3.39 3.38s-1.52 3.38-3.39 3.38c-.9 0-1.76-.35-2.44-1.03l-1.14-1.01-1.51 1.34 1.27 1.12a5.39 5.39 0 0 0 3.82 1.57c2.98 0 5.4-2.41 5.4-5.38s-2.42-5.37-5.4-5.37z'),
};
const ico = (k, cls = '') => `<span class="ico ${cls}" style="display:grid;place-items:center;width:20px;height:20px">${I[k].replace('<svg', '<svg style="width:20px;height:20px;fill:currentColor"')}</span>`;

// ---------- registros (para saber qué canción/lista hay detrás de cada botón) ----------
function makeReg(p) { const m = new Map(); let n = 0; return { clear() { m.clear(); n = 0; }, add(x) { const id = p + (n++); m.set(id, x); return id; }, get: (id) => m.get(id) }; }
const REG = { v: makeReg('v'), b: makeReg('b'), n: makeReg('n'), s: makeReg('s'), m: makeReg('m') };
const getReg = (id) => REG[id?.[0]]?.get(id);

// ---------- piezas ----------
const cover = (t, cls = '') => t?.artwork ? `<img class="${cls}" src="${esc(t.artwork)}" loading="lazy" alt="">` : `<div class="cov ${cls}"></div>`;
const dot = (s) => `<span class="dot" style="background:${SOURCES[s]?.color || 'var(--accent)'}"></span>`;
const badge = (s) => `<span class="badge-src" style="color:${SOURCES[s].color};border-color:${SOURCES[s].color}55;background:${SOURCES[s].color}22">${SOURCES[s].short}</span>`;
const collage = (tracks) => {
  const arts = [...new Map(tracks.filter((t) => t.artwork).map((t) => [t.artwork, t])).values()].slice(0, 4);
  if (arts.length >= 4) return `<div class="cv">${arts.map((t) => `<img src="${esc(t.artwork)}" loading="lazy">`).join('')}</div>`;
  if (arts.length) return `<div class="cv one"><img src="${esc(arts[0].artwork)}" loading="lazy"></div>`;
  return `<div class="cv one" style="display:grid;place-items:center;font-size:42px;color:rgba(255,255,255,.7)">♫</div>`;
};
const openExt = (url) => desk?.openExternal ? desk.openExternal(url) : window.open(url, '_blank');

function trackRow(reg, t, i, o = {}) {
  const id = reg.add(t);
  const now = current()?.ref === t.ref;
  const versions = o.versions || [t];
  return `<div class="tr ${now ? 'now' : ''}" data-act="${o.act || 'row-play'}" data-t="${id}" ${o.list ? `data-list="${o.list}" data-i="${i}"` : ''} ${o.ctx ? `data-ctx="${o.ctx}"` : ''}>
    <div class="n"><span class="num">${now && state.playing ? '♪' : i + 1}</span><span class="pl">▶</span></div>
    ${cover(t)}
    <div style="min-width:0"><div class="tt">${esc(t.title)}</div><div class="ta">${esc(t.artist)}${o.tag ? ` · <b style="color:var(--accent)">${o.tag}</b>` : ''}</div></div>
    <div class="srcs">${versions.map((v) => badge(v.source)).join('')}</div>
    <div class="du">${t.durationMs ? fmt(t.durationMs) : ''}</div>
    <div class="acts">
      <button class="icon-btn" data-act="add" data-t="${id}" title="Añadir a playlist">${ico('add')}</button>
      <button class="icon-btn" data-act="menu" data-t="${id}" ${o.ctx ? `data-ctx="${o.ctx}" data-i="${i}"` : ''} title="Más">${ico('more')}</button>
    </div></div>`;
}
const tracksHead = () => `<div class="tracks-h"><div>#</div><div></div><div>Título</div><div>App</div><div style="text-align:right">⏱</div><div></div></div>`;

// ======================= REGIONES (se redibujan solo si cambian) =======================

const regions = [];
function region(el, deps, render) { regions.push({ el, deps, render, last: null }); }
function renderAll(force = false) {
  for (const r of regions) {
    const d = r.deps();
    if (force || !r.last || d.length !== r.last.length || d.some((x, i) => x !== r.last[i])) { r.last = d; r.render(r.el); }
  }
}
export function rerenderView() { const r = regions.find((x) => x.el.id === 'view'); if (r) { r.last = null; renderAll(); } }

// ---------- barra lateral ----------
function renderNav(el) {
  const items = [['home', '⌂', 'Inicio'], ['search', '⌕', 'Buscar'], ['playlists', '♫', 'Biblioteca'], ['queue', '☰', 'Cola', state.queue.length], ['settings', '⚙', 'Ajustes'], ['look', '🎨', 'Personalizar']];
  const v = ['playlist', 'remote'].includes(state.view) ? 'playlists' : state.view === 'artist' ? '' : state.view;
  el.innerHTML = items.map(([k, ic, lbl, badgeN]) => `<button class="nav-item ${v === k ? 'on' : ''}" data-act="go" data-v="${k}"><span class="ni">${ic}</span><span class="lbl">${lbl}</span>${badgeN ? `<span class="badge">${badgeN}</span>` : ''}</button>`).join('');
  const lists = $('#side-lists');
  lists.innerHTML = `<div class="side-h"><span>Mis playlists</span><button class="icon-btn" style="width:26px;height:26px" data-act="new-pl" title="Nueva playlist">+</button></div>` +
    (state.playlists.length ? state.playlists.map((p) => `<div class="side-pl" data-act="open-pl" data-id="${p.id}">${p.id === LIKES ? '<div class="cov likes-cover" style="display:grid;place-items:center;font-size:15px">❤</div>' : p.tracks[0]?.artwork ? `<img class="cov" src="${esc(p.tracks[0].artwork)}">` : '<div class="cov"></div>'}<span>${esc(p.name)}</span></div>`).join('')
      : `<div class="muted" style="padding:6px 12px;font-size:12.5px">Crea una con + y añade canciones con (+)</div>`);
}

// ---------- buscador: filtro + sugerencias ----------
function renderFilter(el) {
  const has = state.view === 'search' && Object.values(state.results).some((l) => l.length);
  if (!has) { el.innerHTML = ''; return; }
  const f = state.filter;
  el.innerHTML = `<button class="filter-btn ${f ? 'on' : ''}" data-act="filter-menu">${f ? dot(f) + ' ' + SOURCES[f].label : '⚙ Filtros'}</button>`;
}
let sgSel = -1;
function renderSuggest(el) {
  const q = state.query.trim();
  const show = document.activeElement === $('#q') && q && q !== state.lastSearched && state.suggestions.length;
  el.hidden = !show; if (!show) return;
  REG.s.clear(); sgSel = -1;
  const hl = (text) => text.toLowerCase().startsWith(q.toLowerCase()) ? `${esc(text.slice(0, q.length))}<b>${esc(text.slice(q.length))}</b>` : `<b>${esc(text)}</b>`;
  el.innerHTML = state.suggestions.map((s) => {
    const id = REG.s.add(s);
    const icon = s.kind === 'HISTORY' ? '<div class="sg-ic">🕘</div>' : s.kind === 'QUERY' ? '<div class="sg-ic">🔍</div>'
      : s.image ? `<img class="${s.kind === 'ARTIST' ? 'round' : 'sq'}" src="${esc(s.image)}">` : '<div class="sg-ic">♪</div>';
    const sub = s.sub ? `<div class="t2">${dot('SPOTIFY')} ${s.kind === 'TRACK' ? 'Canción · ' + esc(s.sub) : esc(s.sub)}</div>` : '';
    const right = s.kind === 'TRACK' ? '<span class="fill">▶</span>' : `<button class="icon-btn fill" data-act="sg-fill" data-s="${id}" title="Completar">↖</button>`;
    return `<div class="sg" data-act="sg-pick" data-s="${id}">${icon}<div class="t"><div class="t1">${hl(s.text)}</div>${sub}</div>${right}</div>`;
  }).join('');
}

// ---------- vista principal ----------
let lastViewKey = '';
function renderView(el) {
  const key = state.view + ':' + (state.viewArg || '');
  const keep = key === lastViewKey ? el.scrollTop : 0;
  lastViewKey = key;
  REG.v.clear();
  const v = state.view;
  el.innerHTML = v === 'home' ? viewHome() : v === 'search' ? viewSearch() : v === 'queue' ? viewQueue() : v === 'playlists' ? viewPlaylists()
    : v === 'playlist' ? viewPlaylist() : v === 'remote' ? viewRemote() : v === 'settings' ? viewSettings() : v === 'look' ? viewLook()
    : v === 'artist' ? viewArtist() : '';
  el.scrollTop = keep;
  if (v === 'playlists') C.loadLibrary();
}
function viewDeps() {
  const v = state.view; const cur = current()?.ref; const p = state.playing;
  switch (v) {
    case 'home': return [v, state.recs, state.recsLoading, state.spotifyNeedsRelogin, cur, state.homeFilter];
    case 'search': return [v, state.results, state.errors, state.searching, state.filter, cur, p, state.lastSearched, state.history, state.correctedQuery];
    case 'artist': return [v, state.artistPage, cur, p];
    case 'queue': return [v, state.queue, state.index, state.autoplay, p];
    case 'playlists': return [v, state.playlists, state.remotePlaylists, state.libraryLoading, state.libraryNeedsRelogin];
    case 'playlist': return [v, state.viewArg, state.playlists, cur, p];
    case 'remote': return [v, state.openRemote, state.remoteTracks, state.remoteLoading, cur, p];
    case 'settings': return [v, settingsVersion, state.spotifySdk, state.spotifySdkError, state.avatarTick];
    default: return [v];
  }
}
let settingsVersion = 0;

function viewHome() {
  const f = state.homeFilter || null;
  const ok = (t) => !f || t.source === f;
  const recent = playLog.recent(12).filter(ok).slice(0, 6);
  const sections = state.recs.filter((x) => x.id !== 'recent').map((x) => (f ? { ...x, tracks: x.tracks.filter(ok) } : x)).filter((x) => x.tracks.length >= 3);
  const recentList = REG.v.add(recent);
  const recs = sections.map((sec) => `<div class="rec"><h3>${esc(sec.title)}</h3><div class="rsub">${esc(sec.subtitle || '')}</div><div class="carousel">${sec.tracks.map((t) => {
    const id = REG.v.add(t);
    return `<div class="rcard" data-act="vibe" data-t="${id}" title="Suena esta y después música con la misma vibra">${cover(t)}<span class="src-pip">${dot(t.source)}</span>
      <button class="addov" data-act="add" data-t="${id}" title="Añadir a playlist">${ico('add')}</button><div class="playov">▶</div>
      <div class="t1">${esc(t.title)}</div><div class="t2">${esc(t.artist)}</div></div>`;
  }).join('')}</div></div>`).join('');
  const sp = spotify.isConfigured && spotify.isLoggedIn;
  const chip = (lbl, src) => `<button class="chip ${(f || null) === src ? 'on' : ''}" data-act="home-filter" data-s="${src || ''}">${src ? dot(src) + ' ' : ''}${lbl}</button>`;
  return `<div class="row-h"><h1 class="page">${esc(look.title || 'Mi Música')}</h1></div>
    <div class="home-chips">${chip('Todo', null)}${chip('Spotify', 'SPOTIFY')}${chip('SoundCloud', 'SOUNDCLOUD')}${chip('YouTube', 'YOUTUBE')}</div>
    ${recent.length ? `<h2 class="sec">Escuchado recientemente</h2><div class="recent-grid">${recent.map((t, i) => {
      const id = REG.v.add(t); const now = current()?.ref === t.ref;
      return `<div class="rtile glass ${now ? 'now' : ''}" data-act="list-play" data-list="${recentList}" data-i="${i}" data-t="${id}">${cover(t)}<div class="tt"><div class="t1">${esc(t.title)}</div><div class="t2">${dot(t.source)} ${esc(t.artist)}</div></div><div class="playov">▶</div></div>`;
    }).join('')}</div>` : ''}
    <div class="row-h" style="margin-top:8px"><h2 class="sec" style="margin:14px 0 0">Para ti</h2><span class="spacer"></span>${state.recsLoading ? '<span class="loader"></span>' : `<button class="btn" data-act="recs-reload">↻ Actualizar</button>`}</div>
    ${state.spotifyNeedsRelogin ? `<div class="glass card row-h" style="margin:12px 0">${dot('SPOTIFY')}<div class="spacer dimt">Vuelve a iniciar sesión en Spotify para recomendaciones con tu historial</div><button class="btn green" data-act="sp-login">Iniciar sesión</button></div>` : ''}
    ${recs || (state.recsLoading ? '<div class="empty">Buscando recomendaciones…</div>' : `<div class="empty">${f && state.recs.length ? `Todavía no hay recomendaciones de ${SOURCES[f].label}. Escucha algo de ahí y aparecerán.` : 'Escucha algunas canciones y aquí aparecerán recomendaciones para ti.' + (youtube.isConfigured ? '' : ' Con la clave de YouTube también verás las tendencias de tu país.')}</div>`)}
    ${!sp || !youtube.isConfigured ? servicesCard() : ''}`;
}

function servicesCard() {
  const sp = spotify.isConfigured && spotify.isLoggedIn;
  return `<h2 class="sec">Tus servicios</h2>
    <div class="glass card" style="max-width:640px">
      ${[['SPOTIFY', sp, sp ? 'Conectado' : 'Falta iniciar sesión'], ['YOUTUBE', youtube.isConfigured, youtube.isConfigured ? 'Búsqueda activa' : 'Falta la clave'], ['SOUNDCLOUD', true, 'Sin claves · busca dentro de SoundCloud']]
        .map(([s, ok, txt]) => `<div class="row-h" style="padding:6px 0">${dot(s)}<span style="flex:1">${SOURCES[s].label}</span><span class="${ok ? 'ok' : 'muted'}">${txt}</span></div>`).join('')}
      <button class="btn" style="margin-top:10px" data-act="go" data-v="settings">⚙ Conectar en Ajustes</button>
    </div>`;
}

/** Buscar sin nada escrito: búsquedas recientes, servicios y consejos. */
function viewSearchIdle() {
  return `<h1 class="page">Buscar</h1><div class="page-sub">En Spotify, SoundCloud y YouTube a la vez · escribe arriba (Ctrl+K)</div>
    ${state.history.length ? `<h2 class="sec">Búsquedas recientes <span class="spacer"></span><button class="btn" style="padding:6px 12px;font-size:12.5px" data-act="clear-history">Borrar</button></h2>
      <div style="display:flex;flex-wrap:wrap;gap:8px">${state.history.map((h) => `<button class="chip" data-act="search" data-q="${esc(h)}">${esc(h)}</button>`).join('')}</div>` : ''}
    ${servicesCard()}
    <p class="muted" style="max-width:640px;margin-top:16px">Un solo buscador para las 3 apps: si una canción no está en una, aparece desde las otras. Aunque escribas con faltas, también busca lo corregido. También puedes pegar un enlace de Spotify, SoundCloud o YouTube.</p>`;
}

/** Perfil del artista: foto, seguidores, géneros, sus populares y videos de YouTube. */
function viewArtist() {
  const pg = state.artistPage; if (!pg) return '';
  const info = pg.info; const name = info?.name || pg.name;
  const all = [...pg.top, ...pg.youtube]; const list = REG.v.add(all);
  const fmtN = (n) => n >= 1e6 ? (n / 1e6).toFixed(1).replace('.0', '') + ' M' : n >= 1e3 ? (n / 1e3).toFixed(1).replace('.0', '') + ' K' : String(n);
  const rows = (arr, off) => arr.map((t, i) => trackRow(REG.v, t, off + i, { list, act: 'row-play-now' })).join('');
  return `<div class="artist-head">
      <div class="artist-pic">${info?.image ? `<img src="${esc(info.image)}">` : `<span>${esc(name.slice(0, 1).toUpperCase())}</span>`}</div>
      <div><div class="muted" style="font-size:12px;letter-spacing:1.5px">ARTISTA</div><h1 class="page" style="font-size:44px">${esc(name)}</h1>
        ${info?.followers ? `<div class="dimt">${fmtN(info.followers)} seguidores en Spotify</div>` : ''}
        ${info?.genres?.length ? `<div style="display:flex;flex-wrap:wrap;gap:6px;margin-top:8px">${info.genres.slice(0, 4).map((g) => `<span class="chip" style="padding:4px 10px;font-size:12px">${esc(g)}</span>`).join('')}</div>` : ''}
        <div class="row-h" style="margin-top:14px;gap:10px">
          <button class="btn primary" data-act="pl-play" data-list="${list}" ${all.length ? '' : 'disabled'}>▶ Reproducir</button>
          <button class="btn" data-act="pl-shuffle" data-list="${list}" ${all.length ? '' : 'disabled'}>🔀 Aleatorio</button>
          <button class="btn" data-act="sc-open" data-q="${esc(pg.name)}">${dot('SOUNDCLOUD')} Buscar en SoundCloud</button></div></div></div>
    ${pg.loading ? '<div class="empty"><span class="loader"></span></div>' : ''}
    ${pg.top.length ? `<h2 class="sec">Populares</h2><div class="tracks">${tracksHead()}${rows(pg.top.slice(0, 15), 0)}</div>` : ''}
    ${pg.youtube.length ? `<h2 class="sec">En YouTube</h2><div class="tracks">${tracksHead()}${rows(pg.youtube, pg.top.length)}</div>` : ''}
    ${!pg.loading && !all.length ? `<div class="empty">No encontré canciones de ${esc(pg.name)}. Conecta Spotify o YouTube en Ajustes, o búscalo en SoundCloud.</div>` : ''}`;
}

function viewSearch() {
  if (!state.lastSearched) return viewSearchIdle();
  const f = state.filter;
  const groups = f ? (state.results[f] || []).map((t) => ({ key: t.ref, versions: [t], main: t })) : interleave(state.results);
  const errs = groups.length || state.searching ? [] : Object.entries(state.errors).filter(([s]) => !f || s === f);
  const list = REG.v.add(groups.map((g) => g.main));
  const none = !(spotify.isConfigured && spotify.isLoggedIn) && !youtube.isConfigured && !soundcloud.isConfigured;
  return `<h1 class="page">Resultados</h1><div class="page-sub">para «${esc(state.lastSearched)}»${state.searching ? ' · buscando…' : ` · ${groups.length} canciones`}</div>
    ${state.correctedQuery ? `<div class="row-h" style="margin:0 0 10px;gap:8px"><span class="dimt">✨ También busqué «${esc(state.correctedQuery)}»</span><button class="chip" data-act="search" data-q="${esc(state.correctedQuery)}">Solo eso</button></div>` : ''}
    ${errs.length ? `<div class="glass card">${errs.map(([s, e]) => `<div class="row-h">${dot(s)}<span class="dimt">${SOURCES[s].label}: ${esc(e)}</span></div>`).join('')}</div>` : ''}
    ${!state.searching && !groups.length && !errs.length ? `<div class="empty">${none ? 'Conecta Spotify o YouTube en Ajustes para buscar en ellos. SoundCloud no necesita claves: búscalo aquí abajo.' : 'Sin resultados'}</div>` : ''}
    ${groups.length ? `<div class="tracks">${tracksHead()}${groups.map((g, i) => trackRow(REG.v, g.main, i, { versions: g.versions, list, act: 'row-play-now' })).join('')}</div>` : ''}
    ${!state.searching && (!f || f === 'SOUNDCLOUD') ? `<div class="link" style="border-color:#FF550088;background:#FF550022;margin-top:12px;max-width:760px" data-act="sc-open" data-q="${esc(state.lastSearched)}">
      <span>${dot('SOUNDCLOUD')} Buscar «${esc(state.lastSearched)}» en SoundCloud <span class="muted" style="font-weight:500">· elige una canción y suena aquí, sin claves</span></span><span>↗</span></div>` : ''}`;
}

function viewQueue() {
  const list = REG.v.add(state.queue);
  return `<div class="row-h"><h1 class="page">Cola de reproducción</h1><span class="spacer"></span>
      ${state.queue.length ? `<button class="btn" data-act="save-queue">＋ Guardar como playlist</button><button class="btn" data-act="clear-queue">Vaciar</button>` : ''}</div>
    <div class="glass card row-h" style="margin:14px 0;max-width:640px">${ico('inf')}<div class="spacer"><b>Autoplay</b><div class="muted">Al terminar, sigue con canciones parecidas</div></div>
      <button class="toggle ${state.autoplay ? 'on' : ''}" data-act="autoplay"></button></div>
    ${state.queue.length ? `<div class="tracks">${state.queue.map((t, i) => trackRow(REG.v, t, i, { list, act: 'queue-play', ctx: 'queue', tag: state.autoplayRefs.has(t.ref) ? 'Autoplay' : '' })).join('')}</div>`
      : '<div class="empty">La cola está vacía. Busca una canción o pon una playlist.</div>'}`;
}

function viewPlaylists() {
  const spReady = spotify.isConfigured && spotify.isLoggedIn;
  const spLikes = state.remotePlaylists.find((p) => p.isLikes);
  const spLists = state.remotePlaylists.filter((p) => !p.isLikes);
  const likeHint = spLikes ? `${spLikes.count} canciones` : state.libraryNeedsRelogin ? 'Toca para volver a iniciar sesión' : !spReady ? 'Conéctalo en Ajustes' : state.libraryLoading ? 'Cargando…' : 'Toca para cargar';
  const spLikesId = spLikes ? REG.v.add(spLikes) : '';
  return `<div class="row-h"><h1 class="page">Playlists</h1><span class="spacer"></span>${state.libraryLoading ? '<span class="loader"></span>' : '<button class="btn" data-act="lib-reload">↻ Actualizar</button>'}<button class="btn primary" data-act="new-pl">＋ Nueva playlist</button></div>
    <div class="page-sub">Tus me gusta, tus playlists de Spotify y las tuyas, que mezclan apps</div>
    <div class="likes">
      <div class="likecard" style="background:linear-gradient(135deg, #1DB954aa, #1B1830)" data-act="${spLikes ? 'open-remote' : state.libraryNeedsRelogin ? 'sp-login' : !spReady ? 'go' : 'lib-reload'}" data-v="settings" data-r="${spLikesId}">
        <div class="h">❤</div><div><b>Me gusta</b><div class="dimt">Spotify · ${likeHint}</div></div></div>
      <div class="likecard" style="background:linear-gradient(135deg, #FF003377, #1B1830);cursor:default"><div class="h">❤</div><div><b>Me gusta</b><div class="dimt">YouTube · usa la app del teléfono (pronto en PC)</div></div></div>
    </div>
    <h2 class="sec">Mis playlists <small>mezclan Spotify, SoundCloud, YouTube y descargas</small></h2>
    <div class="grid-pl">
      <div class="plcard" data-act="new-pl"><div class="newcard">＋</div><div class="t1">Nueva playlist</div><div class="t2">Añade canciones con (+)</div></div>
      ${state.playlists.map((p) => `<div class="plcard" data-act="open-pl" data-id="${p.id}">${p.id === LIKES ? '<div class="cv one likes-cover" style="display:grid;place-items:center;font-size:64px">❤</div>' : collage(p.tracks)}<div class="t1">${esc(p.name)}</div>
        <div class="t2">${[...new Set(p.tracks.map((t) => t.source))].map(dot).join('')} ${p.tracks.length} canciones</div></div>`).join('')}
    </div>
    ${spLists.length ? `<h2 class="sec">De Spotify</h2><div class="grid-pl">${spLists.map((p) => `<div class="plcard" data-act="open-remote" data-r="${REG.v.add(p)}">
        <div class="cv one">${p.image ? `<img src="${esc(p.image)}" loading="lazy">` : ''}</div><div class="t1">${esc(p.name)}</div><div class="t2">${dot('SPOTIFY')} ${p.count} canciones</div></div>`).join('')}</div>` : ''}`;
}

function viewPlaylist() {
  const p = myPlaylists.get(state.viewArg);
  if (!p) return '<div class="empty">Esta playlist ya no existe</div>';
  const list = REG.v.add(p.tracks);
  const mins = Math.round(p.tracks.reduce((a, t) => a + (t.durationMs || 0), 0) / 60000);
  const heroCv = p.id === LIKES ? '<div class="cv one likes-cover" style="display:grid;place-items:center;font-size:80px">❤</div>' : collage(p.tracks);
  return `<div class="hero">${heroCv}<div><div class="kind">Playlist · Mi Música</div><h1>${esc(p.name)}</h1>
      <div class="dimt">${[...new Set(p.tracks.map((t) => t.source))].map(badge).join(' ')} ${p.tracks.length} canciones${mins ? ` · ${mins} min` : ''}</div>
      <div class="btns"><button class="btn primary" data-act="pl-play" data-list="${list}" ${p.tracks.length ? '' : 'disabled'}>▶ Reproducir</button>
        <button class="btn" data-act="pl-shuffle" data-list="${list}" ${p.tracks.length ? '' : 'disabled'}>🔀 Aleatorio</button>
        ${p.id === LIKES ? '' : `<button class="btn" data-act="pl-rename" data-id="${p.id}">✎ Cambiar nombre</button><button class="btn" data-act="pl-delete" data-id="${p.id}">🗑 Borrar</button>`}</div></div></div>
    ${p.tracks.length ? `<div class="tracks">${tracksHead()}${p.tracks.map((t, i) => trackRow(REG.v, t, i, { list, act: 'list-play', ctx: 'pl:' + p.id })).join('')}</div>`
      : '<div class="empty">Vacía. Busca canciones y usa (+) para añadirlas.</div>'}`;
}

function viewRemote() {
  const p = state.openRemote; if (!p) return '';
  const tr = state.remoteTracks; const list = REG.v.add(tr);
  const cv = p.isLikes ? `<div class="cv one" style="display:grid;place-items:center;font-size:70px;background:linear-gradient(135deg,#1DB954,#1B1830)">❤</div>` : (p.image ? `<div class="cv one"><img src="${esc(p.image)}"></div>` : collage(tr));
  return `<div class="hero">${cv}<div><div class="kind">${p.isLikes ? 'Me gusta' : 'Playlist'} · Spotify</div><h1>${esc(p.isLikes ? 'Tus me gusta' : p.name)}</h1>
      <div class="dimt">${tr.length || p.count} canciones</div>
      <div class="btns"><button class="btn primary" data-act="pl-play" data-list="${list}" ${tr.length ? '' : 'disabled'}>▶ Reproducir</button>
        <button class="btn" data-act="pl-shuffle" data-list="${list}" ${tr.length ? '' : 'disabled'}>🔀 Aleatorio</button>
        <button class="btn" data-act="remote-save" ${tr.length ? '' : 'disabled'}>＋ Guardar en mis playlists</button></div></div></div>
    ${state.remoteLoading ? '<div class="empty"><span class="loader"></span></div>' : ''}
    ${tr.length ? `<div class="tracks">${tracksHead()}${tr.map((t, i) => trackRow(REG.v, t, i, { list, act: 'list-play' })).join('')}</div>` : ''}`;
}

function viewSettings() {
  const sp = spotify; const v = desk?.version || 'web';
  const step = (s) => `<div>${s}</div>`;
  const link = (label, url, color) => `<div class="link" style="border-color:${color}88;background:${color}22" data-act="ext" data-url="${esc(url)}"><span>${label}</span><span>↗</span></div>`;
  const copy = (text) => `<div class="copy" data-act="copy" data-text="${esc(text)}"><span>${esc(text)}</span><span>⧉</span></div>`;
  return `<h1 class="page">Ajustes</h1><div class="page-sub">Las claves se guardan solo en esta PC</div>
  <div class="settings">
    <div class="glass card sc"><h3>${dot('SPOTIFY')} Spotify</h3><p>Requiere Spotify Premium. Spotify suena <b>dentro de Mi Música</b>, sin abrir la app de Spotify. Si apagas «Reproducir dentro de Mi Música», se usa la app de Spotify de la PC.</p>
      <div class="steps">${step('1. Abre tu app en Spotify for Developers (la misma del teléfono) → Settings → Edit.')}</div>
      ${link('Abrir Spotify for Developers', 'https://developer.spotify.com/dashboard', '#1DB954')}
      <div class="steps">${step('2. En «Redirect URIs» escribe esta dirección (clic para copiar), toca <b>Add</b> y luego <b>Save</b>. Déjala junto a la del teléfono, no la borres:')}</div>
      ${copy(sp.redirectUri())}
      <div class="steps">${step('3. Pega el mismo Client ID que usas en el teléfono:')}</div>
      <div class="field"><input type="text" data-pref="spClient" value="${esc(sp.clientId)}" placeholder="Client ID"><button class="btn" data-act="paste" data-target="spClient">Pegar</button></div>
      ${sp.isLoggedIn ? `<div class="row-h"><span class="ok spacer">✔ Sesión iniciada</span><button class="btn" data-act="sp-login">Volver a iniciar</button><button class="btn" data-act="sp-logout">Cerrar sesión</button></div>`
        : `<button class="btn green" style="width:100%;justify-content:center" data-act="sp-login">Iniciar sesión con Spotify</button>`}
      <div class="trow"><div>Reproducir dentro de Mi Música<div class="muted">Sin abrir la app de Spotify (reproductor oficial de Spotify)</div></div>
        <button class="toggle ${prefs.get('spInApp', true) ? 'on' : ''}" data-act="sp-inapp"></button></div>
      <p>${state.spotifySdk === 'ready' ? '<span class="ok">✔ Spotify suena dentro de Mi Música</span>'
        : state.spotifySdk === 'loading' ? 'Preparando el reproductor de Spotify…'
        : state.spotifySdkError ? '⚠ ' + esc(state.spotifySdkError) : prefs.get('spInApp', true) ? 'Inicia sesión para activarlo' : 'Se usa la app de Spotify de la PC'}</p>
      <p>Versión del motor: ${desk?.vmp ? '<span class="ok">firmada ✔</span>' : 'sin firma de castLabs (Spotify puede rechazar el reproductor interno)'}${desk?.version ? ` · app ${esc(desk.version)}` : ''}</p>
      <p>Widevine (DRM de Spotify): ${widevine === null ? 'revisando…' : widevine === true ? '<span class="ok">funciona ✔</span>' : '⚠ ' + esc(widevine)}</p>
    </div>
    ${D.discordAvailable ? `<div class="glass card sc"><h3><span class="dot" style="background:#5865F2"></span> Discord</h3>
      <p>Muestra en tu perfil de Discord lo que suena: «Escuchando Mi Música» con la canción, el artista, la portada y el tiempo. Necesitas la app de Discord abierta en esta PC.</p>
      <div class="steps">${step('1. Entra a Discord Developers → <b>New Application</b> → ponle de nombre <b>Mi Música</b> (es lo que verán tus amigos) → <b>Create</b>.')}</div>
      ${link('Abrir Discord Developers', 'https://discord.com/developers/applications', '#5865F2')}
      <div class="steps">${step('2. Copia el <b>Application ID</b> (en «General Information») y pégalo aquí:')}</div>
      <div class="field"><input type="text" data-pref="discordId" value="${esc(prefs.get('discordId', ''))}" placeholder="Application ID"><button class="btn" data-act="paste" data-target="discordId">Pegar</button></div>
      <div class="trow"><div>Mostrar lo que escucho en Discord</div>
        <button class="toggle ${prefs.get('discordOn', false) ? 'on' : ''}" data-act="dc-toggle"></button></div>
      <p>${!prefs.get('discordOn', false) ? 'Apagado' : !prefs.get('discordId', '') ? 'Pega el Application ID' : D.discordStatus === 'ok' ? '<span class="ok">✔ Conectado con Discord</span>'
        : D.discordStatus.startsWith('error') ? '⚠ ' + esc(D.discordStatus.slice(7) || 'Discord rechazó la conexión') : 'Buscando la app de Discord… (ábrela en esta PC)'}</p>
    </div>` : ''}
    <div class="glass card sc"><h3>☺ Avatar sin letra</h3><p>Cuando una canción no tiene letra, baila un avatar en su lugar. Ahora: <b>${esc(AV.avatarPrefs.choice === 'auto' ? 'Automático (según el género)' : AV.activeAvatar().name)}</b></p>
      <button class="btn accent" data-act="avatar-sheet">Elegir avatar</button>
      <div class="trow"><div>Que se mueva con la música<div class="muted">Lee el sonido que sale de la PC (no el micrófono)</div></div>
        <button class="toggle ${AV.listen.active ? 'on' : ''}" data-act="avatar-listen"></button></div>
    </div>
    <div class="glass card sc"><h3>${dot('YOUTUBE')} YouTube</h3><p>Pega la misma clave de API que usas en el teléfono (Google Cloud).</p>
      ${link('Abrir credenciales de Google Cloud', 'https://console.cloud.google.com/apis/credentials', '#FF0033')}
      <div class="field"><input type="password" data-pref="ytKey" value="${esc(youtube.key)}" placeholder="Clave de API"><button class="btn" data-act="paste" data-target="ytKey">Pegar</button></div>
    </div>
    <div class="glass card sc"><h3>${dot('SOUNDCLOUD')} SoundCloud</h3><p>No necesitas claves ni cuenta de desarrollador: suena con el reproductor oficial de SoundCloud. Al buscar, usa «Buscar en SoundCloud» al final de los resultados, o pega un enlace de SoundCloud.</p>
      <button class="btn" style="background:#FF5500;color:#fff" data-act="sc-open" data-q="">Explorar SoundCloud</button>
    </div>
    <div class="glass card sc"><h3>🎨 Personalizar</h3><p>Fondo, tu foto o GIF, colores, efectos y nombre.</p><button class="btn accent" data-act="go" data-v="look">Abrir Personalizar</button>
      <h3 style="margin-top:18px">ℹ️ Mi Música para PC</h3><p>Versión ${esc(v)}. Se actualiza sola desde tu GitHub.</p>
      ${desk?.checkUpdates ? '<button class="btn" data-act="check-updates">Buscar actualizaciones</button>' : ''}
      <p style="margin-top:12px">Atajos: <b>Espacio</b> reproducir/pausa · <b>Ctrl+K</b> buscar · <b>Ctrl+→/←</b> siguiente/anterior · <b>Ctrl+L</b> letra · <b>Esc</b> cerrar</p>
    </div>
  </div>`;
}

function viewLook() {
  const L = look;
  const sl = (key, label, val, min, max, step, shown) => `<div class="slider"><span>${label}</span><input type="range" data-look="${key}" min="${min}" max="${max}" step="${step}" value="${val}"><span class="v" data-lv="${key}">${shown}</span></div>`;
  const seg = (v, label) => `<button class="chip ${L.bgMode === v ? 'on' : ''}" data-act="bg-mode" data-v="${v}">${label}</button>`;
  return `<div class="row-h"><h1 class="page">Personalizar</h1><span class="spacer"></span><button class="btn" data-act="look-reset">Restablecer</button></div>
  <div class="page-sub">Los cambios se ven al instante</div>
  <div class="settings">
    <div class="glass card sc"><h3>Fondo</h3>
      <div class="seg">${seg('ARTWORK', 'Portada')}${seg('PHOTO', 'Tu foto o GIF')}${seg('GRADIENT', 'Degradado')}</div>
      ${L.bgMode === 'PHOTO' ? `<p>Una foto o un GIF animado de tu PC, o el enlace directo de un GIF:</p>
        <div class="field"><button class="btn" data-act="pick-photo">🖼 Elegir archivo…</button><input type="file" id="photo-file" accept="image/*" hidden></div>
        <div class="field"><input type="text" id="gif-url" placeholder="https://…gif" value="${esc(L.photoUrl)}"><button class="btn accent" data-act="gif-url">Usar</button></div>` : ''}
      ${L.bgMode === 'GRADIENT' ? `<div style="display:flex;flex-wrap:wrap;gap:10px;margin-top:10px">${GRADIENTS.map(([n, c], i) => `<div class="gsw ${L.gradient === i ? 'on' : ''}" data-act="gradient" data-i="${i}"><div style="background:linear-gradient(180deg,${c.join(',')})"></div>${n}</div>`).join('')}</div>` : ''}
      ${L.bgMode === 'ARTWORK' ? '<p>Usa la portada de la canción que está sonando.</p>' : ''}
      ${L.bgMode !== 'GRADIENT' ? sl('blur', 'Desenfoque', L.blur, 0, 1, 0.01, Math.round(L.blur * 100) + '%') : ''}
      ${sl('dim', 'Oscurecer', L.dim, 0, 1, 0.01, Math.round(L.dim * 100) + '%')}
      <div class="trow"><div>Portada en «Reproduciendo»<div class="muted">Al abrir la canción, el fondo es su portada</div></div><button class="toggle ${L.npArt ? 'on' : ''}" data-act="look-toggle" data-k="npArt"></button></div>
    </div>
    <div class="glass card sc"><h3>Efectos</h3>
      <div style="display:flex;flex-wrap:wrap;gap:8px">${EFFECTS.map(([k, n]) => `<button class="chip ${L.fx === k ? 'on' : ''}" data-act="fx" data-v="${k}">${n}</button>`).join('')}</div>
      ${L.fx !== 'NONE' ? `<div style="margin-top:12px">
        ${sl('fxAmount', 'Cantidad', L.fxAmount, 0, 1, 0.01, Math.round(12 + L.fxAmount * 228))}
        ${sl('fxSpeed', 'Velocidad', L.fxSpeed, 0.2, 3, 0.05, L.fxSpeed.toFixed(1) + 'x')}
        ${sl('fxSize', 'Tamaño', L.fxSize, 0.5, 2, 0.05, L.fxSize.toFixed(1) + 'x')}
        ${sl('fxOpacity', 'Opacidad', L.fxOpacity, 0.15, 1, 0.01, Math.round(L.fxOpacity * 100) + '%')}
        <div class="trow"><div>Usar mi color principal</div><button class="toggle ${L.fxAccent ? 'on' : ''}" data-act="look-toggle" data-k="fxAccent"></button></div></div>` : ''}
    </div>
    <div class="glass card sc"><h3>Color principal</h3>
      <div class="swatches">${SWATCHES.map((c) => `<div class="sw ${L.accent.toUpperCase() === c ? 'on' : ''}" style="background:${c}" data-act="accent" data-c="${c}"></div>`).join('')}</div>
      <p>O cualquier tono:</p><input type="range" class="hue" data-look="hue" min="0" max="360" step="1" value="0">
      <div class="row-h" style="margin-top:12px"><button class="chip on">Letra</button><span style="color:var(--accent);font-weight:700">Así se ve</span><span class="dot" style="background:var(--accent);width:14px;height:14px"></span></div>
    </div>
    <div class="glass card sc"><h3>Vidrio y nombre</h3>
      ${sl('glass', 'Efecto vidrio', L.glass, 0.4, 1.8, 0.05, L.glass < 0.75 ? 'Sutil' : L.glass > 1.3 ? 'Intenso' : 'Normal')}
      <p>Nombre de la app:</p><input class="txt" style="width:100%" type="text" data-look-text="title" maxlength="24" value="${esc(L.title)}">
    </div>
  </div>`;
}

// ---------- barra del reproductor ----------
function renderBar(el) {
  REG.b.clear();
  const t = current();
  applyLook();
  if (!t) {
    el.innerHTML = `<div class="b-now"><div class="cov" style="width:58px;height:58px;border-radius:10px"></div><div class="t"><div class="t1 muted">Nada sonando</div><div class="t2">Busca una canción para empezar</div></div></div>
      <div class="b-mid"><div class="b-ctl">${['shuffle', 'prev'].map((k) => `<button class="ctl">${I[k]}</button>`).join('')}<button class="playbtn">${I.play}</button>${['next', 'repeat'].map((k) => `<button class="ctl">${I[k]}</button>`).join('')}</div>
      <div class="prog"><span class="l">0:00</span><div class="track"><div class="fill"></div></div><span class="r">0:00</span></div></div><div class="b-right">${volHtml()}</div>`;
    return;
  }
  const id = REG.b.add(t);
  el.innerHTML = `<div class="b-now">${t.artwork ? `<img src="${esc(t.artwork)}" data-act="np-open">` : '<div class="cov" data-act="np-open" style="width:58px;height:58px;border-radius:10px"></div>'}
      <div class="t"><div class="t1" data-act="np-open">${esc(t.title)}</div><div class="t2">${dot(t.source)} ${esc(t.artist)}</div></div>
      <button class="icon-btn like ${myPlaylists.has(LIKES, t) ? 'on' : ''}" data-act="like" title="Guardar en Mis me gusta">${myPlaylists.has(LIKES, t) ? '♥' : '♡'}</button>
      <button class="icon-btn" data-act="add" data-t="${id}" title="Añadir a playlist">${ico('add')}</button></div>
    <div class="b-mid"><div class="b-ctl">
      <button class="ctl ${state.shuffle ? 'on' : ''}" data-act="shuffle" title="Aleatorio">${I.shuffle}</button>
      <button class="ctl" data-act="prev" title="Anterior (Ctrl+←)">${I.prev}</button>
      <button class="playbtn" data-act="toggle" title="Reproducir/Pausar (Espacio)">${state.busy ? '<span class="loader" style="width:18px;height:18px;border-top-color:var(--ink)"></span>' : state.playing ? I.pause : I.play}</button>
      <button class="ctl" data-act="next" title="Siguiente (Ctrl+→)">${I.next}</button>
      <button class="ctl ${state.repeat !== 'OFF' ? 'on' : ''}" data-act="repeat" title="Repetir">${state.repeat === 'ONE' ? I.repeat1 : I.repeat}</button></div>
      <div class="prog"><span class="l" id="pos">0:00</span><div class="track" id="seek"><div class="fill" id="seek-fill"></div><div class="knob" id="seek-knob"></div></div><span class="r" id="dur">0:00</span></div></div>
    <div class="b-right">
      <button class="ctl ${state.showLyrics && state.npOpen ? 'on' : ''}" data-act="lyrics" title="Letra (Ctrl+L)">${I.lyrics}</button>
      <button class="ctl ${state.autoplay ? 'on' : ''}" data-act="autoplay" title="Autoplay">${I.inf}</button>
      <button class="ctl ${state.view === 'queue' ? 'on' : ''}" data-act="go" data-v="queue" title="Cola">${I.queue}</button>
      ${volHtml()}
      <button class="ctl ${state.npOpen ? 'on' : ''}" data-act="np-toggle" title="Reproduciendo">${I.expand}</button></div>`;
}
const volHtml = () => `<button class="ctl" data-act="mute" title="Volumen">${state.volume ? I.vol : I.mute}</button><input class="vol" type="range" min="0" max="100" value="${state.volume}" id="vol">`;

// ---------- Reproduciendo ----------
function renderNP(el) {
  el.hidden = !state.npOpen;
  if (!state.npOpen) return;
  const t = current();
  if (!t) { set({ npOpen: false }); return; }
  const video = t.source === 'YOUTUBE' && state.ytVideo;
  el.innerHTML = `<div class="np-top"><button class="icon-btn glass" style="width:44px;height:44px;border-radius:50%" data-act="np-close" title="Cerrar (Esc)">${ico('down')}</button>
      <div class="from"><small>REPRODUCIENDO DESDE</small><b>${SOURCES[t.source].label}</b></div>
      ${t.source === 'YOUTUBE' ? `<div class="switch2 glass"><button class="${video ? '' : 'on'}" data-act="yt-mode" data-v="0">♪ Canción</button><button class="${video ? 'on' : ''}" data-act="yt-mode" data-v="1">▶ Video</button></div>` : ''}
      ${state.showLyrics && AV.avatarShown() && !showPlainFor(t) ? `<button class="chip on" data-act="avatar-sheet">☺ Avatar: ${esc(AV.avatarLabel())}</button>` : `<button class="chip ${state.showLyrics ? 'on' : ''}" data-act="lyrics-np">✎ Letra</button>`}</div>
    <div class="np-body ${state.showLyrics ? 'lyr' : ''}">
      <div class="np-media">${video ? '<div id="np-video" class="np-video"></div>' : `<img class="np-art" src="${esc(t.artworkHd || t.artwork || '')}" onerror="this.src='${esc(t.artwork || '')}'">`}
        <div class="np-meta"><div class="t1">${esc(t.title)} <button class="like ${myPlaylists.has(LIKES, t) ? 'on' : ''}" data-act="like" title="Guardar en Mis me gusta">${myPlaylists.has(LIKES, t) ? '♥' : '♡'}</button></div>
          <div class="t2"><span class="artist-link" data-act="artist" title="Ver perfil del artista">${esc(t.artist)}</span></div></div></div>
      <div class="np-lyrics" id="np-lyrics">${lyricsHtml()}</div>
    </div>`;
  lyrActive = -1;
}
let plainFor = null;
const showPlainFor = (t) => plainFor && t && plainFor === t.ref;
function lyricsHtml() {
  const l = state.lyrics; const t = current();
  if (state.lyricsLoading) return '<div class="lyr-msg"><span class="loader"></span></div>';
  if (AV.avatarShown() && !showPlainFor(t)) return avatarCard(l);
  if (!l) return '<div class="lyr-msg">No encontré la letra de esta canción</div>';
  if (l.synced.length) return `<div class="lyr-scroll" id="lyr-scroll">${l.synced.map((x, i) => `<div class="ll" data-act="lyr-seek" data-ms="${x.timeMs}" data-li="${i}">${esc(x.text || '♪')}</div>`).join('')}</div>`;
  if (l.plain) return `<div class="lyr-scroll" style="padding:20px 6px"><div class="lyr-plain">${esc(l.plain)}</div></div>`;
  return '<div class="lyr-msg">♪ Instrumental ♪</div>';
}

/** Tarjeta del avatar (va donde normalmente está la letra). */
function avatarCard(l) {
  AV.resolveGenre();
  const av = AV.activeAvatar();
  const cap = l?.synced?.length ? 'Modo avatar' : l?.instrumental ? 'Instrumental' : 'Sin letra disponible';
  return `<div class="av-card">
    <div class="av-cap">${cap}</div><button class="av-x" data-act="lyrics-np" title="Cerrar">✕</button>
    <canvas class="av-fig" data-avatar="${av.id}"></canvas>
    ${!AV.listen.active ? `<button class="av-listen" style="color:${av.accent};background:${av.accent}22" data-act="avatar-listen">🎧 Que se mueva con la música</button>` : ''}
    <canvas class="av-viz" data-avatar="${av.id}" data-kind="viz"></canvas>
    <button class="av-name" data-act="avatar-sheet"><span class="dot" style="background:${av.accent}"></span> ${esc(av.name)}</button>
    ${l?.plain ? '<button class="av-plain" data-act="show-plain">Ver letra</button>' : ''}
  </div>`;
}

/** Menú para elegir avatar (Automático + 4 + tu GIF). */
function avatarSheetHtml() {
  const choice = AV.avatarPrefs.choice; const auto = AV.autoAvatar(); const cu = AV.customAvatar(); const imp = state.avatarImport;
  const opt = (id, title, sub, preview, badge = '') => `<div class="sheet-opt av-opt ${choice === id ? 'on' : ''}" data-act="avatar-pick" data-id="${id}">${preview}
    <div style="flex:1;min-width:0"><div style="font-weight:650">${esc(title)} ${badge}</div><div class="muted" style="font-size:12.5px">${esc(sub)}</div></div><div class="chk">✓</div></div>`;
  const prev = (id) => `<canvas class="av-prev" data-avatar="${id}" data-preview="1"></canvas>`;
  return `<div class="sheet-bg" data-act="avatar-close"></div>
    <div class="sheet" data-stop>
      <div class="grab"></div>
      <div class="sheet-head"><button class="btn" data-act="avatar-close">✕ Cerrar</button><b>Avatar cuando no hay letra</b><span style="width:90px"></span></div>
      <div class="sheet-list">
        ${opt('auto', 'Automático (Según el género)', `Ahora: ${auto.name} · cambia con cada canción`, `<div class="av-prev av-auto" style="color:${auto.accent}">✦</div>`, '<span class="av-badge">Recomendado</span>')}
        ${AV.AVATARS.map((a) => opt(a.id, a.name, 'Ideal para ' + a.style, prev(a.id))).join('')}
        <div class="av-sec"><b>Tu propio avatar</b><div class="muted" style="font-size:12.5px">Sube un GIF o un video (por ejemplo tu avatar de Roblox bailando) y la app le quita el fondo liso. Los videos se ven completos y sin sonido.</div></div>
        ${imp != null ? `<div class="muted" style="padding:6px 4px">Quitando el fondo… ${Math.round(imp * 100)}%</div><div class="track" style="height:5px"><div class="fill" style="width:${imp * 100}%"></div></div>`
          : cu ? opt('custom', cu.kind === 'video' ? 'Tu video' : 'Tu GIF', cu.method === 'liso' ? 'Fondo quitado' : cu.method === 'complicado' ? 'Con su fondo (era complicado)' : 'Con su fondo original', prev('custom'))
            + `<div class="row-h" style="gap:8px;margin:6px 0"><button class="btn" data-act="avatar-gif">Cambiar GIF o video</button>${cu.method === 'liso' ? '<button class="btn" data-act="avatar-bg" data-v="0">Dejar el fondo</button>' : '<button class="btn" data-act="avatar-bg" data-v="1">Quitar el fondo</button>'}</div>`
            + (cu.method === 'liso' ? `<div class="trow" style="margin:4px 4px 8px"><div>Recorte<div class="muted" style="font-size:12px">Más = quita también sombras y bordes parecidos al fondo</div></div>
                <input type="range" min="15" max="170" step="1" value="${AV.cutTol.value}" id="avatar-tol" style="width:180px"></div>` : '')
            : '<button class="btn" style="margin:6px 0" data-act="avatar-gif">＋ Subir un GIF o video</button>'}
        <div class="trow glass" style="padding:12px 14px;border-radius:14px;margin-top:10px"><div>Mostrar el avatar aunque haya letra<div class="muted" style="font-size:12.5px">Modo avatar: en la tarjeta de la letra siempre baila el avatar</div></div>
          <button class="toggle ${AV.avatarPrefs.always ? 'on' : ''}" data-act="avatar-always"></button></div>
      </div>
      <input type="file" id="avatar-gif-file" accept="image/gif,image/png,image/webp,video/*" hidden>
    </div>`;
}

/** Ventanita con los artistas de una colaboración. */
function artistPicker(names) {
  const root = $('#modal-root');
  root.innerHTML = `<div class="modal-bg" data-act="modal-close"><div class="modal" data-stop style="min-width:360px"><h3>Artistas</h3><p class="muted" style="margin:0 0 8px">Toca uno para ver su perfil</p>
    ${names.map((n, i) => `<div class="side-pl" style="padding:8px" data-act="artist-pick" data-a="${esc(n)}"><div class="artist-mini" id="am-${i}">${esc(n.slice(0, 1).toUpperCase())}</div><span style="flex:1;font-weight:600">${esc(n)}</span><span class="muted">›</span></div>`).join('')}</div></div>`;
  names.forEach((n, i) => C.artistInfo(n).then((info) => { const el = $('#am-' + i); if (el && info?.image) el.innerHTML = `<img src="${esc(info.image)}">`; }));
}

// ---------- hoja "Añadir a playlist" ----------
let sheetNew = false;
function plCover(p) {
  if (p.id === LIKES) return '<div class="pc likes-cover">❤</div>';
  return `<div class="pc">${p.tracks[0]?.artwork ? `<img src="${esc(p.tracks[0].artwork)}">` : '♫'}</div>`;
}
function renderModal(el) {
  const t = state.addToPlaylist;
  if (!t && state.avatarSheet) { el.innerHTML = avatarSheetHtml(); return; }
  if (!t) { if (!el.querySelector('.closing') && !el.querySelector('.modal-bg')) el.innerHTML = ''; return; }
  myPlaylists.likes();
  const liked = myPlaylists.has(LIKES, t);
  const lists = [myPlaylists.get(LIKES), ...state.playlists.filter((p) => p.id !== LIKES)];
  el.innerHTML = `<div class="sheet-bg" data-act="sheet-close"></div>
    <div class="sheet" data-stop>
      <div class="grab"></div>
      <div class="sheet-head"><button class="btn" data-act="sheet-close">✕ Cerrar</button><b>Guardar en playlist</b><button class="btn accent" data-act="sheet-new">＋ Crear playlist</button></div>
      <div class="sheet-track">${cover(t)}<div style="min-width:0;flex:1"><div style="font-weight:650;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">${esc(t.title)}</div>
        <div class="muted">${esc(t.artist)}</div>${liked ? '<div class="sheet-saved">❤ Guardada en Mis me gusta</div>' : ''}</div></div>
      ${sheetNew ? `<div class="field"><input type="text" id="atp-new" class="txt" placeholder="Nombre de la nueva playlist"><button class="btn accent" data-act="atp-new">Crear</button></div>` : ''}
      <div class="sheet-list">${lists.map((p) => `<div class="sheet-opt ${myPlaylists.has(p.id, t) ? 'on' : ''}" data-act="atp-toggle" data-id="${p.id}">${plCover(p)}
        <div style="flex:1;min-width:0"><div style="font-weight:600">${esc(p.name)}</div><div class="muted" style="font-size:12.5px">${p.tracks.length} canciones</div></div><div class="chk">✓</div></div>`).join('')}</div>
    </div>`;
  if (sheetNew) setTimeout(() => $('#atp-new')?.focus(), 30);
}
function closeSheet() {
  const root = $('#modal-root');
  root.querySelector('.sheet')?.classList.add('closing'); root.querySelector('.sheet-bg')?.classList.add('closing');
  sheetNew = false;
  setTimeout(() => { root.innerHTML = ''; set({ addToPlaylist: null }); }, 240);
}
/** (+): guarda en "Mis me gusta" y abre la hoja para elegir más playlists */
function openAddSheet(t) {
  if (!t) return;
  if (!myPlaylists.has(LIKES, t)) { myPlaylists.toggle(LIKES, t); toast('❤ Añadida a Mis me gusta'); }
  sheetNew = false;
  set({ addToPlaylist: t });
}

// ---------- diálogos ----------
function prompt2(title, initial, onOk) {
  const root = $('#modal-root');
  root.innerHTML = `<div class="modal-bg" data-act="modal-close"><div class="modal" data-stop><h3>${esc(title)}</h3>
    <input class="txt" style="width:100%" type="text" id="p2" value="${esc(initial)}"><div class="acts"><button class="btn" data-act="modal-close">Cancelar</button><button class="btn accent" id="p2ok">Guardar</button></div></div></div>`;
  const inp = $('#p2'); inp.focus(); inp.select();
  const ok = () => { const v = inp.value.trim(); if (v) { root.innerHTML = ''; onOk(v); } };
  $('#p2ok').onclick = ok; inp.onkeydown = (e) => { if (e.key === 'Enter') ok(); };
}
function confirm2(title, text, okLabel, onOk) {
  const root = $('#modal-root');
  root.innerHTML = `<div class="modal-bg" data-act="modal-close"><div class="modal" data-stop><h3>${esc(title)}</h3><p class="dimt">${esc(text)}</p>
    <div class="acts"><button class="btn" data-act="modal-close">Cancelar</button><button class="btn accent" id="c2ok">${esc(okLabel)}</button></div></div></div>`;
  $('#c2ok').onclick = () => { root.innerHTML = ''; onOk(); };
}

// ---------- menú contextual ----------
function openMenu(x, y, t, ctx, idx) {
  const m = $('#menu'); REG.m.clear();
  const id = REG.m.add(t);
  const items = [
    ['▶ Reproducir ahora', 'm-play'], ['☰ Añadir a la cola', 'm-queue'], ['＋ Añadir a playlist…', 'add'],
  ];
  const plId = ctx?.startsWith('pl:') ? ctx.slice(3) : null;
  let extra = '';
  if (plId) extra = `<hr><button data-act="m-up" data-id="${plId}" data-i="${idx}">↑ Subir</button><button data-act="m-down" data-id="${plId}" data-i="${idx}">↓ Bajar</button><button data-act="m-remove" data-id="${plId}" data-i="${idx}">✕ Quitar de la playlist</button>`;
  if (ctx === 'queue') extra = `<hr><button data-act="m-qremove" data-i="${idx}">✕ Quitar de la cola</button>`;
  const open = t.source === 'SPOTIFY' ? `https://open.spotify.com/track/${t.ref.split(':').pop()}` : t.source === 'YOUTUBE' ? `https://www.youtube.com/watch?v=${t.ref}` : t.ref;
  m.innerHTML = items.map(([l, a]) => `<button data-act="${a}" data-t="${id}">${l}</button>`).join('') + extra +
    `<hr><button data-act="ext" data-url="${esc(open)}">↗ Abrir en ${SOURCES[t.source].label}</button><button data-act="copy" data-text="${esc(open)}">⧉ Copiar enlace</button>`;
  m.hidden = false;
  const r = m.getBoundingClientRect();
  m.style.left = Math.min(x, innerWidth - r.width - 8) + 'px';
  m.style.top = Math.min(y, innerHeight - r.height - 8) + 'px';
}
function openFilterMenu(btn) {
  const m = $('#menu');
  const total = Object.values(state.results).reduce((a, l) => a + l.length, 0);
  const opts = [[null, 'Todo', total], ...SOURCE_ORDER.filter((s) => state.results[s]?.length).map((s) => [s, SOURCES[s].label, state.results[s].length])];
  m.innerHTML = opts.map(([s, l, n]) => `<button data-act="set-filter" data-s="${s || ''}">${s ? dot(s) : '∞'} <span style="flex:1">${l}</span><span class="muted">${n}</span>${state.filter === s ? ' ✓' : ''}</button>`).join('');
  m.hidden = false;
  const b = btn.getBoundingClientRect();
  m.style.left = Math.min(b.left, innerWidth - 240) + 'px'; m.style.top = b.bottom + 6 + 'px';
}

// ======================= ACCIONES =======================

const actions = {
  go: (el) => { set({ view: el.dataset.v, viewArg: null, npOpen: false }); if (el.dataset.v === 'search') setTimeout(() => $('#q')?.focus(), 30); },
  search: (el) => { $('#q').value = el.dataset.q; C.search(el.dataset.q); },
  'clear-history': () => { prefs.set('history', []); set({ history: [] }); },
  'recs-reload': () => C.loadRecs(true),
  vibe: (el) => P.playVibe(getReg(el.dataset.t)),
  'home-filter': (el) => set({ homeFilter: el.dataset.s || null }),
  like: () => { const t = current(); if (!t) return; toast(myPlaylists.toggle(LIKES, t) ? '❤ Guardada en Mis me gusta' : 'Quitada de Mis me gusta'); renderAll(true); },
  artist: () => { const t = current(); if (!t) return; const names = C.splitArtists(t.artist); if (names.length > 1) artistPicker(names); else C.openArtist(names[0] || t.artist); },
  'artist-pick': (el) => { $('#modal-root').innerHTML = ''; C.openArtist(el.dataset.a); },
  'avatar-sheet': () => set({ avatarSheet: true }),
  'avatar-close': () => { const root = $('#modal-root'); root.querySelector('.sheet')?.classList.add('closing'); root.querySelector('.sheet-bg')?.classList.add('closing'); setTimeout(() => { root.innerHTML = ''; set({ avatarSheet: false }); }, 240); },
  'avatar-pick': (el) => { AV.avatarPrefs.choice = el.dataset.id; actions['avatar-close'](); renderAll(true); },
  'avatar-always': (el) => { AV.avatarPrefs.always = !AV.avatarPrefs.always; el.classList.toggle('on', AV.avatarPrefs.always); renderAll(true); },
  'avatar-gif': () => $('#avatar-gif-file')?.click(),
  'avatar-bg': async (el) => { try { const on = el.dataset.v === '1'; if (AV.customAvatar()?.kind === 'video') await AV.importVideo(null, on); else await AV.importGif(null, on); } catch (e) { toast(e.message); } },
  'avatar-listen': async () => { if (AV.listen.active) { AV.stopListening(); prefs.set('avatarListen', false); } else await AV.startListening(true); settingsVersion++; renderAll(true); },
  'show-plain': () => { plainFor = current()?.ref || null; renderAll(true); },
  'row-play-now': (el) => P.playNow(getReg(el.dataset.t)),
  'row-play': (el) => P.playNow(getReg(el.dataset.t)),
  'list-play': (el) => P.playAll(getReg(el.dataset.list), +el.dataset.i),
  'queue-play': (el) => P.playIndex(+el.dataset.i),
  'pl-play': (el) => P.playAll(getReg(el.dataset.list), 0, false),
  'pl-shuffle': (el) => P.playAll(getReg(el.dataset.list), 0, true),
  add: (el) => { closeMenu(); openAddSheet(getReg(el.dataset.t)); },
  menu: (el, e) => { const r = el.getBoundingClientRect(); openMenu(r.left - 200, r.bottom, getReg(el.dataset.t), el.dataset.ctx, +el.dataset.i); e.stopPropagation(); },
  'm-play': (el) => { closeMenu(); P.playNow(getReg(el.dataset.t)); },
  'm-queue': (el) => { closeMenu(); P.addToQueue(getReg(el.dataset.t)); },
  'm-up': (el) => { closeMenu(); myPlaylists.move(el.dataset.id, +el.dataset.i, +el.dataset.i - 1); },
  'm-down': (el) => { closeMenu(); myPlaylists.move(el.dataset.id, +el.dataset.i, +el.dataset.i + 1); },
  'm-remove': (el) => { closeMenu(); myPlaylists.removeAt(el.dataset.id, +el.dataset.i); },
  'm-qremove': (el) => { closeMenu(); P.removeFromQueue(+el.dataset.i); },
  'filter-menu': (el, e) => { openFilterMenu(el); e.stopPropagation(); },
  'set-filter': (el) => { closeMenu(); set({ filter: el.dataset.s || null }); },
  toggle: () => P.togglePlay(), next: () => P.next(), prev: () => P.previous(),
  shuffle: () => P.toggleShuffle(), repeat: () => P.cycleRepeat(), autoplay: () => P.toggleAutoplay(),
  mute: () => { const v = state.volume ? 0 : (prefs.get('lastVol', 80) || 80); if (state.volume) prefs.set('lastVol', state.volume); P.setVolume(v); renderAll(true); },
  'np-open': () => openNP(), 'np-toggle': () => state.npOpen ? set({ npOpen: false }) : openNP(), 'np-close': () => set({ npOpen: false }),
  lyrics: () => { if (!state.npOpen) { if (!state.showLyrics) P.toggleLyrics(); openNP(); } else P.toggleLyrics(); },
  'lyrics-np': (el) => { P.toggleLyrics(); el.classList.toggle('on', state.showLyrics); },
  'lyr-seek': (el) => P.seek(+el.dataset.ms),
  'yt-mode': (el) => { const on = el.dataset.v === '1'; prefs.set('ytVideo', on); set({ ytVideo: on }); },
  'save-queue': () => C.saveQueueAsPlaylist(), 'clear-queue': () => P.clearQueue(),
  'new-pl': () => prompt2('Nueva playlist', '', (n) => { const p = C.createPlaylistWith(n, null); set({ view: 'playlist', viewArg: p.id }); }),
  'open-pl': (el) => set({ view: 'playlist', viewArg: el.dataset.id, npOpen: false }),
  'pl-rename': (el) => { const p = myPlaylists.get(el.dataset.id); prompt2('Cambiar nombre', p.name, (n) => myPlaylists.rename(p.id, n)); },
  'pl-delete': (el) => { const p = myPlaylists.get(el.dataset.id); confirm2(`¿Borrar «${p.name}»?`, 'Las canciones no se borran, solo la playlist.', 'Borrar', () => { myPlaylists.remove(p.id); set({ view: 'playlists' }); }); },
  'open-remote': (el) => { const p = getReg(el.dataset.r); if (p) C.openRemote(p); else set({ view: 'settings' }); },
  'remote-save': () => C.saveRemoteCopy(),
  'lib-reload': () => C.loadLibrary(true),
  'atp-toggle': (el) => {
    const t = state.addToPlaylist; const p = myPlaylists.get(el.dataset.id) || myPlaylists.likes();
    const added = myPlaylists.toggle(p.id, t);
    toast(added ? `Añadida a «${p.name}»` : `Quitada de «${p.name}»`);
    rerenderSheet();
  },
  'atp-new': () => { const n = $('#atp-new')?.value.trim(); if (!n) return; C.createPlaylistWith(n, state.addToPlaylist); sheetNew = false; rerenderSheet(); },
  'sheet-new': () => { sheetNew = !sheetNew; rerenderSheet(); },
  'sheet-close': () => closeSheet(),
  'modal-close': (el, e) => { if (e.target.closest('[data-stop]') && !e.target.closest('[data-act="modal-close"]:not(.modal-bg)')) return; $('#modal-root').innerHTML = ''; set({ addToPlaylist: null }); },
  'sp-login': () => C.spotifyLogin(),
  'dc-toggle': (el) => { const on = !prefs.get('discordOn', false); D.setDiscordOn(on); el.classList.toggle('on', on); settingsVersion++; set({}); },
  'sc-open': (el) => C.openSoundCloud(el.dataset.q || ''),
  'sp-inapp': (el) => { const on = !prefs.get('spInApp', true); prefs.set('spInApp', on); el.classList.toggle('on', on); if (on) P.initSpotifySdk(); settingsVersion++; set({}); }, 'sp-logout': () => { C.spotifyLogout(); settingsVersion++; set({}); },
  ext: (el) => { closeMenu(); openExt(el.dataset.url); },
  copy: (el) => { closeMenu(); navigator.clipboard.writeText(el.dataset.text).then(() => toast('Copiado')); },
  paste: async (el) => { try { const v = (await navigator.clipboard.readText()).trim(); const inp = $(`[data-pref="${el.dataset.target}"]`); inp.value = v; inp.dispatchEvent(new Event('input', { bubbles: true })); } catch { toast('No se pudo pegar: usa Ctrl+V'); } },
  'check-updates': () => { desk?.checkUpdates?.(); toast('Buscando actualizaciones…'); },
  'install-update': () => desk?.installUpdate?.(),
  'sg-pick': (el) => { const s = getReg(el.dataset.s); $('#q').blur(); if (s.kind === 'TRACK' && s.track) { P.playNow(s.track); set({ suggestions: [] }); } else { $('#q').value = s.text; C.search(s.text); } },
  'sg-fill': (el, e) => { e.stopPropagation(); const s = getReg(el.dataset.s); const q = $('#q'); q.value = s.text + ' '; q.focus(); C.onQueryChange(q.value); },
  // personalizar
  'bg-mode': (el) => { look.bgMode = el.dataset.v; if (look.bgMode === 'PHOTO' && !look.hasPhoto && !look.photoUrl) { saveLook(); rerenderView(); $('#photo-file')?.click(); return; } saveLook(); rerenderView(); },
  'pick-photo': () => $('#photo-file')?.click(),
  'gif-url': () => { const u = $('#gif-url').value.trim(); if (/^https?:\/\//.test(u)) { setPhotoUrl(u); toast('Fondo actualizado ✔'); } else toast('Pega un enlace que empiece con http'); },
  gradient: (el) => { look.gradient = +el.dataset.i; saveLook(); rerenderView(); },
  fx: (el) => { look.fx = el.dataset.v; saveLook(); rerenderView(); },
  accent: (el) => { look.accent = el.dataset.c; saveLook(); rerenderView(); },
  'look-toggle': (el) => { look[el.dataset.k] = !look[el.dataset.k]; saveLook(); el.classList.toggle('on', look[el.dataset.k]); },
  'look-reset': () => confirm2('¿Restablecer la apariencia?', 'Vuelven el fondo, color, efectos, vidrio y nombre originales.', 'Restablecer', () => { resetLook(); rerenderView(); }),
};

function closeMenu() { $('#menu').hidden = true; }
function rerenderSheet() { const r = regions.find((x) => x.el.id === 'modal-root'); if (r) { renderModal(r.el); r.last = r.deps(); } }
function openNP() { set({ npOpen: true }); P.loadLyrics(); }

// ======================= INICIO DE LA INTERFAZ =======================

export function initUI() {
  D.initDiscord(() => { settingsVersion++; set({}); });
  region($('#nav'), () => [state.view, state.queue.length, state.playlists], renderNav);
  region($('#filter-slot'), () => [state.view, state.results, state.filter], renderFilter);
  region($('#suggest'), () => [state.suggestions, state.lastSearched, sgFocus], renderSuggest);
  region($('#view'), viewDeps, renderView);
  region($('#bar'), () => [current()?.ref, state.playing, state.busy, state.shuffle, state.repeat, state.showLyrics, state.npOpen, state.autoplay, state.view === 'queue', state.playlists], renderBar);
  region($('#np'), () => [state.npOpen, current()?.ref, state.lyrics, state.lyricsLoading, state.ytVideo, state.playlists, state.avatarTick, plainFor], renderNP);
  region($('#modal-root'), () => [state.addToPlaylist, state.avatarSheet, state.avatarImport, state.avatarTick], renderModal);
  subscribe(() => renderAll());
  renderAll(true);

  // ---- clics ----
  document.addEventListener('click', (e) => {
    const el = e.target.closest('[data-act]');
    if (!el) { closeMenu(); return; }
    if (el.dataset.act !== 'menu' && el.dataset.act !== 'filter-menu') closeMenu();
    const fn = actions[el.dataset.act];
    if (fn) { fn(el, e); }
  });
  document.addEventListener('contextmenu', (e) => {
    const el = e.target.closest('[data-t]');
    if (!el) return;
    e.preventDefault();
    const t = getReg(el.dataset.t); if (t) openMenu(e.clientX, e.clientY, t, el.dataset.ctx, +el.dataset.i);
  });

  // ---- buscador ----
  const q = $('#q');
  q.addEventListener('input', () => { $('#q-clear').hidden = !q.value; C.onQueryChange(q.value); });
  q.addEventListener('focus', () => { sgFocus = true; set({}); });
  q.addEventListener('blur', () => setTimeout(() => { sgFocus = false; set({}); }, 150));
  q.addEventListener('keydown', (e) => {
    const items = $$('#suggest .sg');
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      if (!items.length || $('#suggest').hidden) return;
      e.preventDefault(); sgSel = (sgSel + (e.key === 'ArrowDown' ? 1 : -1) + items.length) % items.length;
      items.forEach((x, i) => x.classList.toggle('sel', i === sgSel)); items[sgSel].scrollIntoView({ block: 'nearest' });
    } else if (e.key === 'Enter') {
      if (sgSel >= 0 && items[sgSel] && !$('#suggest').hidden) { items[sgSel].click(); return; }
      q.blur(); C.search(q.value);
    } else if (e.key === 'Escape') { q.blur(); }
  });
  $('#q-clear').onclick = () => { q.value = ''; $('#q-clear').hidden = true; C.onQueryChange(''); q.focus(); if (state.view === 'search') set({ lastSearched: '', results: {}, correctedQuery: null }); };

  // ---- deslizadores / campos ----
  document.addEventListener('input', (e) => {
    const el = e.target;
    if (el.id === 'vol') { P.setVolume(+el.value); return; }
    if (el.id === 'avatar-tol') { AV.cutTol.value = +el.value; return; }
    if (el.dataset.pref) {
      if (el.dataset.pref === 'spClient') spotify.clientId = el.value; else if (el.dataset.pref === 'ytKey') youtube.key = el.value;
      else if (el.dataset.pref === 'discordId') { D.setDiscordId(el.value); }
      else if (el.dataset.pref === 'scClient') soundcloud.clientId = el.value; else if (el.dataset.pref === 'scSecret') soundcloud.secret = el.value;
      return;
    }
    if (el.dataset.look) {
      const k = el.dataset.look; const v = +el.value; const lv = $(`[data-lv="${k}"]`);
      if (k === 'hue') { look.accent = hsvToHex(v, 0.6, 1).toUpperCase(); }
      else look[k] = v;
      if (lv) lv.textContent = k === 'fxAmount' ? Math.round(12 + v * 228) : k === 'fxSpeed' || k === 'fxSize' ? v.toFixed(1) + 'x' : k === 'glass' ? (v < 0.75 ? 'Sutil' : v > 1.3 ? 'Intenso' : 'Normal') : Math.round(v * 100) + '%';
      saveLook();
    }
    if (el.dataset.lookText) { look[el.dataset.lookText] = el.value.trim() || 'Mi Música'; saveLook(); }
  });
  document.addEventListener('change', async (e) => {
    if (e.target.id === 'photo-file' && e.target.files?.[0]) { await setPhotoFile(e.target.files[0]); toast('Fondo actualizado ✔'); rerenderView(); }
    if (e.target.id === 'avatar-gif-file' && e.target.files?.[0]) {
      const f = e.target.files[0];
      try { if (f.type.startsWith('video/')) await AV.importVideo(f, true); else await AV.importGif(f, true); } catch (err) { toast(err.message || 'No pude usar ese archivo'); }
    }
    // Recorte: en video se nota al instante; en GIF se vuelve a recortar al soltar
    if (e.target.id === 'avatar-tol' && AV.customAvatar()?.kind === 'gif') { try { await AV.importGif(null, true); } catch {} }
  });

  // ---- barra de progreso: clic y arrastre ----
  let dragging = false;
  const seekAt = (e) => { const tr = $('#seek'); if (!tr) return; const r = tr.getBoundingClientRect(); const f = Math.max(0, Math.min(1, (e.clientX - r.left) / r.width)); return f * state.durationMs; };
  document.addEventListener('pointerdown', (e) => { if (e.target.closest('#seek') && state.durationMs) { dragging = true; dragPos = seekAt(e); e.preventDefault(); } });
  document.addEventListener('pointermove', (e) => { if (dragging) dragPos = seekAt(e); });
  document.addEventListener('pointerup', (e) => { if (dragging) { dragging = false; P.seek(seekAt(e)); dragPos = null; } });

  // ---- teclado ----
  document.addEventListener('keydown', (e) => {
    const typing = /INPUT|TEXTAREA/.test(document.activeElement?.tagName);
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') { e.preventDefault(); q.focus(); q.select(); return; }
    if (e.key === 'Enter' && document.activeElement?.id === 'atp-new') { actions['atp-new'](); return; }
    if (e.key === 'Escape') { closeMenu(); if (state.addToPlaylist) closeSheet(); else if ($('#modal-root').innerHTML) $('#modal-root').innerHTML = ''; else if (state.npOpen) set({ npOpen: false }); return; }
    if (typing) return;
    if (e.code === 'Space') { e.preventDefault(); P.togglePlay(); }
    else if ((e.ctrlKey || e.metaKey) && e.key === 'ArrowRight') P.next();
    else if ((e.ctrlKey || e.metaKey) && e.key === 'ArrowLeft') P.previous();
    else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'l') { e.preventDefault(); actions.lyrics(); }
  });
  $('#lyr-scroll')?.addEventListener('wheel', () => { userScrolledAt = Date.now(); });
  document.addEventListener('wheel', (e) => { if (e.target.closest('#lyr-scroll')) userScrolledAt = Date.now(); }, { passive: true });

  // ---- canción elegida en la ventana de SoundCloud ----
  desk?.onSoundCloudPick?.(async (pick) => { const t = await C.onSoundCloudPick(pick); if (t) openAddSheet(t); });

  // ---- actualizaciones de la app de PC ----
  desk?.onUpdate?.((u) => {
    const box = $('#update-box');
    if (u.state === 'downloading') box.innerHTML = `⬇ Descargando versión ${esc(u.version || '')}… ${u.percent ? Math.round(u.percent) + '%' : ''}`;
    else if (u.state === 'ready') box.innerHTML = `<b>Nueva versión ${esc(u.version || '')} lista</b><div class="muted" style="margin:4px 0 8px">${esc((u.notes || '').slice(0, 160))}</div><button class="btn accent" data-act="install-update">Reiniciar y actualizar</button>`;
    else if (u.state === 'none') toast('Ya tienes la última versión ✔');
    else if (u.state === 'error') box.innerHTML = '';
  });

  requestAnimationFrame(loop);
}
let sgFocus = false, dragPos = null, lyrActive = -1, userScrolledAt = 0;

// ======================= CADA CUADRO: progreso, letra y video =======================

function loop() {
  requestAnimationFrame(loop);
  const t = current();
  // progreso
  const pos = dragPos ?? state.positionMs; const dur = state.durationMs;
  const fill = $('#seek-fill');
  if (fill) {
    const f = dur > 0 ? Math.min(1, pos / dur) : 0;
    fill.style.width = f * 100 + '%'; $('#seek-knob').style.left = f * 100 + '%';
    $('#pos').textContent = fmt(pos); $('#dur').textContent = dur > 0 ? fmt(dur) : '--:--';
  }
  document.body.classList.toggle('np-open', !!state.npOpen);
  // letra sincronizada
  const body = $('.np-body'); if (body) body.classList.toggle('lyr', state.showLyrics);
  const lines = state.lyrics?.synced;
  const sc = $('#lyr-scroll');
  if (sc && lines?.length) {
    let a = -1; for (let i = 0; i < lines.length; i++) { if (lines[i].timeMs <= state.positionMs + 250) a = i; else break; }
    if (a !== lyrActive) {
      lyrActive = a;
      $$('.ll', sc).forEach((el, i) => { el.classList.toggle('on', i === a); el.classList.toggle('past', i < a); });
      const el = sc.children[a];
      if (el && Date.now() - userScrolledAt > 4000) sc.scrollTo({ top: el.offsetTop - sc.clientHeight * 0.38, behavior: 'smooth' });
    }
  }
  // video de YouTube sobre su hueco (o escondido detrás, sonando)
  const host = $('#yt-host'); const slot = $('#np-video');
  if (t?.source === 'YOUTUBE' && state.ytVideo && state.npOpen && slot) {
    const r = slot.getBoundingClientRect();
    host.classList.add('show');
    Object.assign(host.style, { left: r.left + 'px', top: r.top + 'px', width: r.width + 'px', height: r.height + 'px' });
  } else if (host.classList.contains('show') || host.style.left !== '0px') {
    host.classList.remove('show');
    Object.assign(host.style, { left: '0px', top: '0px', width: '320px', height: '180px' });
  }
}
