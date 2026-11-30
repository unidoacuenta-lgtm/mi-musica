// Estado de la app + guardado en este navegador (localStorage)

const KEY = 'mm.';

export const prefs = {
  get(k, def) {
    try { const v = localStorage.getItem(KEY + k); return v === null ? def : JSON.parse(v); } catch { return def; }
  },
  set(k, v) {
    try { localStorage.setItem(KEY + k, JSON.stringify(v)); } catch (e) { console.warn('No se pudo guardar', k, e); }
  },
  del(k) { try { localStorage.removeItem(KEY + k); } catch {} },
};

export const state = {
  view: 'home',          // home | search | playlists | playlist | remote | queue | settings | look
  viewArg: null,
  query: '',
  lastSearched: '',
  searching: false,
  results: {},           // SPOTIFY|YOUTUBE|SOUNDCLOUD -> [track]
  errors: {},
  filter: null,
  suggestions: [],
  history: prefs.get('history', []),

  queue: [],
  index: -1,
  playing: false,
  positionMs: 0,
  durationMs: 0,
  busy: false,
  shuffle: prefs.get('shuffle', false),
  repeat: prefs.get('repeat', 'OFF'),   // OFF | ALL | ONE
  autoplay: prefs.get('autoplay', true),
  autoplayRefs: new Set(),
  volume: prefs.get('volume', 80),
  ytVideo: prefs.get('ytVideo', false),
  showLyrics: prefs.get('showLyrics', true),
  npOpen: false,

  lyrics: null, lyricsLoading: false, lyricsFor: null,

  recs: [], recsLoading: false, spotifyNeedsRelogin: false,

  playlists: prefs.get('playlists', []),           // [{id,name,tracks}]
  remotePlaylists: [], libraryLoading: false, libraryNeedsRelogin: false,
  remoteTracks: [], remoteLoading: false, openRemote: null,

  addToPlaylist: null,   // track for the "add to playlist" dialog
  spotifySdk: 'off', spotifySdkError: null,   // reproductor de Spotify dentro de la app
  ytLinked: false,
};

export const current = () => state.queue[state.index] || null;

// ---- suscripción: redibuja en el siguiente cuadro (agrupa muchos cambios en uno) ----
const listeners = new Set();
let scheduled = false;
export function subscribe(fn) { listeners.add(fn); return () => listeners.delete(fn); }
export function set(patch) {
  Object.assign(state, patch);
  if (!scheduled) {
    scheduled = true;
    requestAnimationFrame(() => { scheduled = false; listeners.forEach((f) => f()); });
  }
}

// ---- aviso flotante ----
let toastTimer = null;
export function toast(msg, ms = 3800) {
  if (!msg) return;
  const el = document.getElementById('toast');
  if (!el) return;
  el.textContent = msg;
  el.classList.add('show');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.classList.remove('show'), ms);
}

// ---- utilidades ----
export const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
export const fmt = (ms) => { const s = Math.max(0, Math.floor((ms || 0) / 1000)); return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`; };
export const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

export const SOURCES = {
  SPOTIFY: { label: 'Spotify', color: '#1DB954', short: 'Spotify' },
  SOUNDCLOUD: { label: 'SoundCloud', color: '#FF5500', short: 'SC' },
  YOUTUBE: { label: 'YouTube', color: '#FF0033', short: 'YT' },
};
export const SOURCE_ORDER = ['SPOTIFY', 'SOUNDCLOUD', 'YOUTUBE'];

// ---- historial de reproducción (para recomendaciones) ----
export const playLog = {
  entries: prefs.get('playlog', []),   // [{at, t}]
  add(t) {
    this.entries.unshift({ at: Date.now(), t });
    if (this.entries.length > 400) this.entries.length = 400;
    prefs.set('playlog', this.entries);
  },
  recent(n) {
    const seen = new Set(); const out = [];
    for (const e of this.entries) { const k = mergeKey(e.t); if (!seen.has(k)) { seen.add(k); out.push(e.t); } if (out.length >= n) break; }
    return out;
  },
  recentKeys(n) { return new Set(this.entries.slice(0, n).map((e) => mergeKey(e.t))); },
  playedKeys() { return new Set(this.entries.map((e) => mergeKey(e.t))); },
  lastOf(src) { return this.entries.find((e) => e.t.source === src)?.t || null; },
  /** Tus canciones más repetidas en Mi Música */
  mostPlayed(n) {
    const c = new Map(); const first = new Map();
    for (const { t } of this.entries) { const k = mergeKey(t); c.set(k, (c.get(k) || 0) + 1); if (!first.has(k)) first.set(k, t); }
    return [...c.entries()].filter(([, v]) => v >= 2).sort((a, b) => b[1] - a[1]).slice(0, n).map(([k]) => first.get(k));
  },
  /** Las que te gustaban hace tiempo y ya no pones (más de 2 semanas) */
  forgotten(n) {
    const cut = Date.now() - 14 * 86400000;
    const recent = new Set(this.entries.filter((e) => e.at >= cut).map((e) => mergeKey(e.t)));
    const c = new Map(); const first = new Map();
    for (const { at, t } of this.entries) { if (at >= cut) continue; const k = mergeKey(t); if (recent.has(k)) continue; c.set(k, (c.get(k) || 0) + 1); if (!first.has(k)) first.set(k, t); }
    return [...c.entries()].sort((a, b) => b[1] - a[1]).slice(0, n).map(([k]) => first.get(k));
  },
  topArtists(n) {
    const now = Date.now(); const score = new Map(); const disp = new Map();
    for (const { at, t } of this.entries) {
      const a = primaryArtist(t); if (!a) continue;
      const k = a.toLowerCase(); const days = (now - at) / 86400000;
      score.set(k, (score.get(k) || 0) + 1 / (1 + days / 7)); if (!disp.has(k)) disp.set(k, a);
    }
    return [...score.entries()].sort((a, b) => b[1] - a[1]).slice(0, n).map(([k]) => disp.get(k));
  },
};

// ---- la misma canción en varias apps → una sola fila ----
const norm = (s) => s.toLowerCase().normalize('NFD').replace(/\p{M}/gu, '')
  .replace(/\s(ft|feat|featuring)\.?\s.*$/i, ' ')
  .replace(/\([^)]*\)|\[[^\]]*]|\b(official|oficial|video|videoclip|lyrics?|letra|audio|hd|hq|4k|visualizer|mv)\b/gi, ' ')
  .replace(/[^a-z0-9]/g, '');

export function primaryArtist(t) {
  let a = t.artist || '';
  if (t.source !== 'SPOTIFY' && t.title.includes(' - ')) a = t.title.split(' - ')[0];
  return a.split(/,|&| x | X | y | feat| Feat| ft\.| Ft\./)[0].replace(/vevo|official|oficial|- topic/gi, '').trim();
}

export function mergeKey(t) {
  let title = t.title || ''; let artist = t.artist || '';
  if (t.source !== 'SPOTIFY' && title.includes(' - ')) { const i = title.indexOf(' - '); artist = title.slice(0, i); title = title.slice(i + 3); }
  const first = artist.split(/,|&| x | X | y | feat| ft\./)[0].replace(/vevo|official/gi, '');
  const nt = norm(title);
  return nt ? norm(first) + '|' + nt : `${t.source}:${t.ref}`;
}

export function interleave(results) {
  const groups = new Map();
  const max = Math.max(0, ...Object.values(results).map((l) => l.length));
  for (let i = 0; i < max; i++) for (const s of SOURCE_ORDER) {
    const t = results[s]?.[i]; if (!t) continue;
    const k = mergeKey(t); if (!groups.has(k)) groups.set(k, []);
    const g = groups.get(k); if (!g.some((x) => x.source === t.source)) g.push(t);
  }
  return [...groups.entries()].map(([key, versions]) => ({
    key, versions: versions.sort((a, b) => SOURCE_ORDER.indexOf(a.source) - SOURCE_ORDER.indexOf(b.source)),
    get main() { return this.versions[0]; },
  }));
}

// ---- playlists propias ("Mis me gusta" es la primera y especial) ----
export const LIKES = 'likes';
export const myPlaylists = {
  likes() {
    let p = state.playlists.find((x) => x.id === LIKES);
    if (!p) { p = { id: LIKES, name: 'Mis me gusta', tracks: [] }; state.playlists.unshift(p); }
    return p;
  },
  has(id, t) { return !!this.get(id)?.tracks.some((x) => x.source === t.source && x.ref === t.ref); },
  /** Añade o quita; devuelve true si quedó dentro. */
  toggle(id, t) {
    if (id === LIKES) this.likes();
    const p = this.get(id); if (!p) return false;
    const i = p.tracks.findIndex((x) => x.source === t.source && x.ref === t.ref);
    if (i >= 0) p.tracks.splice(i, 1); else p.tracks.push(t);
    this.save(); return i < 0;
  },
  save() { prefs.set('playlists', state.playlists); set({ playlists: [...state.playlists] }); },
  get(id) { return state.playlists.find((p) => p.id === id); },
  create(name, tracks = []) {
    const p = { id: Date.now().toString(36), name: (name || '').trim() || 'Mi playlist', tracks: [...tracks] };
    const at = state.playlists[0]?.id === LIKES ? 1 : 0; // "Mis me gusta" siempre primero
    state.playlists.splice(at, 0, p); this.save(); return p;
  },
  rename(id, name) { const p = this.get(id); if (p && name.trim()) { p.name = name.trim(); this.save(); } },
  remove(id) { if (id === LIKES) return; state.playlists = state.playlists.filter((p) => p.id !== id); this.save(); },
  add(id, t) {
    const p = this.get(id); if (!p) return false;
    if (p.tracks.some((x) => x.source === t.source && x.ref === t.ref)) return false;
    p.tracks.push(t); this.save(); return true;
  },
  removeAt(id, i) { const p = this.get(id); if (p) { p.tracks.splice(i, 1); this.save(); } },
  move(id, from, to) {
    const p = this.get(id); if (!p || to < 0 || to >= p.tracks.length) return;
    const [x] = p.tracks.splice(from, 1); p.tracks.splice(to, 0, x); this.save();
  },
};
