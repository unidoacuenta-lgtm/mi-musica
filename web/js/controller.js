// Búsqueda, autocompletado, recomendaciones y biblioteca (me gusta / playlists)
import { state, set, prefs, toast, myPlaylists } from './store.js';
import { spotify, youtube, soundcloud, suggestQueries, buildRecs, ApiError } from './services.js';
import { playNow, providers } from './player.js';

// ======================= BÚSQUEDA =======================

let searchSeq = 0;
export async function search(q) {
  const text = (q ?? state.query).trim();
  if (!text) return;
  set({ query: text, lastSearched: text, suggestions: [] });
  if (handleLink(text)) return;
  const history = [text, ...state.history.filter((h) => h.toLowerCase() !== text.toLowerCase())].slice(0, 12);
  prefs.set('history', history);
  const seq = ++searchSeq;
  set({ history, view: 'search', results: {}, errors: {}, filter: null, searching: true });
  // Cada plataforma busca por su cuenta; las que no están listas no muestran aviso
  const jobs = Object.values(providers).filter((p) => p.searchUnavailableReason === null).map(async (p) => {
    try { const r = await p.search(text); if (seq === searchSeq) set({ results: { ...state.results, [p.source]: r } }); }
    catch (e) { if (seq === searchSeq) set({ errors: { ...state.errors, [p.source]: e.message } }); }
  });
  await Promise.all(jobs);
  if (seq === searchSeq) set({ searching: false });
}

/** Si es un enlace de Spotify/YouTube/SoundCloud lo reproduce directo. */
export function handleLink(raw) {
  const m = raw.match(/https?:\/\/\S+/); if (!m) return false;
  const url = new URL(m[0]); const host = url.host.replace(/^(www|m|music)\./, '');
  (async () => {
    try {
      const p = Object.values(providers).find((x) => x.handlesLink(host));
      if (!p) throw new ApiError('Ese enlace no es de Spotify, YouTube ni SoundCloud');
      const t = await p.getMetadata(m[0]);
      if (t) playNow(t);
    } catch (e) { toast(e.message); }
  })();
  return true;
}

// ======================= AUTOCOMPLETADO =======================

let sgTimer = null, sgSeq = 0;
export function onQueryChange(text) {
  state.query = text;
  clearTimeout(sgTimer);
  const q = text.trim();
  if (!q || q.includes('://')) { set({ suggestions: [] }); return; }
  const hist = state.history.filter((h) => h.toLowerCase().includes(q.toLowerCase()) && h.toLowerCase() !== q.toLowerCase()).slice(0, 2).map((h) => ({ kind: 'HISTORY', text: h }));
  let spot = [], preds = [];
  const publish = () => {
    const names = new Set([...hist, ...spot.filter((s) => s.kind === 'ARTIST')].map((s) => s.text.toLowerCase()));
    const seen = new Set();
    const all = [...hist, ...spot, ...preds].filter((s) => {
      const k = s.kind[0] + s.text.toLowerCase(); if (seen.has(k)) return false; seen.add(k);
      return s.kind !== 'QUERY' || (!names.has(s.text.toLowerCase()) && s.text.toLowerCase() !== q.toLowerCase());
    }).slice(0, 10);
    set({ suggestions: all });
  };
  publish();
  const seq = ++sgSeq;
  sgTimer = setTimeout(async () => {
    const sp = (spotify.isConfigured && spotify.isLoggedIn) ? spotify.quick(q).catch(() => null) : Promise.resolve(null);
    const yt = suggestQueries(q);
    preds = (await yt).slice(0, 6).map((t) => ({ kind: 'QUERY', text: t }));
    if (seq === sgSeq) publish();
    const r = await sp;
    if (r) spot = [...r.artists.map((a) => ({ kind: 'ARTIST', text: a.name, sub: 'Artista', image: a.image })),
      ...r.tracks.map((t) => ({ kind: 'TRACK', text: t.title, sub: t.artist, image: t.artwork, track: t }))];
    if (seq === sgSeq) publish();
  }, 220);
}

// ======================= PARA TI =======================

export async function loadRecs() {
  if (state.recsLoading) return;
  set({ recsLoading: true });
  try {
    const { sections, needsRelogin } = await buildRecs();
    set({ recs: sections, spotifyNeedsRelogin: needsRelogin });
  } catch (e) { console.warn(e); }
  set({ recsLoading: false });
}

// ======================= BIBLIOTECA (Spotify) =======================

let libLoadedAt = 0;
const remoteCache = new Map();
export async function loadLibrary(force = false) {
  if (state.libraryLoading) return;
  if (!force && state.remotePlaylists.length && Date.now() - libLoadedAt < 300000) return;
  if (!(spotify.isConfigured && spotify.isLoggedIn)) { set({ remotePlaylists: [] }); return; }
  set({ libraryLoading: true });
  try {
    const likes = await spotify.likedCount();
    const lists = await spotify.myPlaylists();
    set({ remotePlaylists: [{ source: 'SPOTIFY', id: 'likes', name: 'Tus me gusta', image: null, count: likes, isLikes: true }, ...lists], libraryNeedsRelogin: false });
    libLoadedAt = Date.now();
  } catch (e) {
    if (/40[13]|scope/i.test(e.message)) set({ libraryNeedsRelogin: true }); else toast(e.message);
  }
  set({ libraryLoading: false });
}

export async function openRemote(p) {
  set({ openRemote: p, remoteTracks: [], view: 'remote' });
  const key = `${p.source}:${p.id}`;
  if (remoteCache.has(key)) { set({ remoteTracks: remoteCache.get(key) }); return; }
  set({ remoteLoading: true });
  try {
    const list = p.isLikes ? await spotify.likedTracks() : await spotify.playlistTracks(p.id);
    remoteCache.set(key, list);
    if (state.openRemote === p) set({ remoteTracks: list });
  } catch (e) { toast(e.message); }
  set({ remoteLoading: false });
}

export function saveRemoteCopy() {
  const p = state.openRemote; if (!p || !state.remoteTracks.length) return;
  const name = p.isLikes ? `Me gusta de ${p.source === 'SPOTIFY' ? 'Spotify' : 'YouTube'}` : p.name;
  myPlaylists.create(name, state.remoteTracks);
  toast(`Guardada en tus playlists como «${name}»`);
}

// ======================= PLAYLISTS PROPIAS =======================

export function addToPlaylist(id, t) {
  const p = myPlaylists.get(id); if (!p) return;
  toast(myPlaylists.add(id, t) ? `Añadida a «${p.name}»` : `Ya estaba en «${p.name}»`);
}
export function createPlaylistWith(name, t) {
  const p = myPlaylists.create(name, t ? [t] : []);
  toast(t ? `Playlist «${p.name}» creada con ${t.title}` : `Playlist «${p.name}» creada`);
  return p;
}
export function saveQueueAsPlaylist() {
  if (!state.queue.length) return;
  const d = new Date();
  const p = myPlaylists.create(`Mi cola ${d.getDate()}/${d.getMonth() + 1} ${d.getHours()}:${String(d.getMinutes()).padStart(2, '0')}`, state.queue);
  toast(`Cola guardada como «${p.name}»`);
}

// ======================= SPOTIFY: sesión =======================

export async function spotifyLogin() {
  if (!spotify.isConfigured) { toast('Primero pega tu Client ID de Spotify'); return; }
  await spotify.login();
}
export function spotifyLogout() { spotify.logout(); set({ remotePlaylists: [] }); toast('Sesión de Spotify cerrada'); }

// ======================= SOUNDCLOUD sin claves =======================

/** Abre SoundCloud dentro de la app (en la PC, una ventana de SoundCloud con botón para reproducir aquí). */
export function openSoundCloud(q) {
  const url = q ? `https://soundcloud.com/search/sounds?q=${encodeURIComponent(q)}` : 'https://soundcloud.com/discover';
  if (window.mimusica?.openSoundCloud) window.mimusica.openSoundCloud(url);
  else window.open(url, '_blank');
}

/** Llega desde la ventana de SoundCloud: reproducir o añadir la canción elegida. */
export async function onSoundCloudPick({ url, action }) {
  try {
    const t = await soundcloud.fromUrl(url);
    if (action === 'add') return t; // la interfaz abre el panel de playlists
    playNow(t);
  } catch (e) { toast(e.message); }
  return null;
}
