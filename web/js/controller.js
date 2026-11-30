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
  set({ history, view: 'search', results: {}, errors: {}, filter: null, searching: true, correctedQuery: null });
  // Cada plataforma busca por su cuenta; las que no están listas no muestran aviso
  const jobs = Object.values(providers).filter((p) => p.searchUnavailableReason === null).map(async (p) => {
    try { const r = await p.search(text); if (seq === searchSeq) set({ results: { ...state.results, [p.source]: r } }); }
    catch (e) { if (seq === searchSeq) set({ errors: { ...state.errors, [p.source]: e.message } }); }
  });
  const fixP = spellFix(text).catch(() => null);
  await Promise.all(jobs);
  // Corrector: si había una falta, también buscamos lo corregido (YouTube ya tolera faltas; así no gastamos su cuota)
  const fixed = await fixP;
  if (fixed && seq === searchSeq) {
    set({ correctedQuery: fixed });
    await Promise.all(Object.values(providers).filter((p) => p.searchUnavailableReason === null && p.source !== 'YOUTUBE').map(async (p) => {
      try {
        const extra = await p.search(fixed); if (seq !== searchSeq) return;
        const orig = state.results[p.source] || []; const mixed = []; const seen = new Set();
        for (let i = 0; i < Math.max(orig.length, extra.length); i++) for (const t of [extra[i], orig[i]]) if (t && !seen.has(t.ref)) { seen.add(t.ref); mixed.push(t); }
        const errors = { ...state.errors }; delete errors[p.source];
        set({ results: { ...state.results, [p.source]: mixed }, errors });
      } catch {}
    }));
  }
  if (seq === searchSeq) set({ searching: false });
}

/** Devuelve la búsqueda corregida si la escrita tiene una falta (o null si está bien escrita). */
async function spellFix(q) {
  const norm = (s) => s.toLowerCase().normalize('NFD').replace(/\p{M}+/gu, '').replace(/[^\p{L}\p{N} ]/gu, ' ').replace(/\s+/g, ' ').trim();
  const nq = norm(q); if (nq.length < 3) return null;
  const preds = await suggestQueries(q);
  if (preds.some((p) => norm(p).startsWith(nq))) return null;
  if (!preds.length) {
    // Ni Google la reconoce: probamos quitando una palabra (la mal escrita) para encontrar al menos al artista
    const words = nq.split(' ');
    if (words.length < 2 || words.length > 5) return null;
    const tries = await Promise.all(words.map(async (_, i) => {
      const rest = words.filter((__, j) => j !== i).join(' ');
      if (rest.length < 3) return null;
      return (await suggestQueries(rest)).some((p) => norm(p).startsWith(rest)) ? rest : null;
    }));
    return tries.find(Boolean) || null;
  }
  const cand = preds[0].trim().split(/\s+/).slice(0, nq.split(' ').length).join(' ');
  return cand && norm(cand) !== nq ? cand : null;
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

/** "Para ti": se muestra lo guardado al instante y solo se rehace cada 3 horas (o con ↻), para no saturar a Spotify. */
export async function loadRecs(force = false) {
  if (state.recsLoading) return;
  const cached = prefs.get('recsCache', null);
  const fresh = cached && Date.now() - cached.at < 3 * 3600e3;
  if (!state.recs.length && cached?.sections?.length) set({ recs: cached.sections });
  if (!force && fresh && (state.recs.length || cached.sections?.length)) return;
  set({ recsLoading: true });
  try {
    const { sections, needsRelogin } = await buildRecs();
    if (sections.length || !state.recs.length) set({ recs: sections });
    set({ spotifyNeedsRelogin: needsRelogin });
    prefs.set('recsCache', { at: Date.now(), sections });
  } catch (e) { console.warn(e); }
  set({ recsLoading: false });
}

// ======================= PERFIL DE ARTISTA =======================

const artistCache = new Map();
/** Foto y géneros de un artista (para la ventanita de colaboraciones). */
export async function artistInfo(name) {
  const k = name.toLowerCase();
  if (artistCache.has(k)) return artistCache.get(k);
  if (!(spotify.isConfigured && spotify.isLoggedIn)) return null;
  const info = await spotify.findArtist(name).catch(() => null);
  artistCache.set(k, info); return info;
}

/** Abre el perfil: foto, géneros y seguidores (Spotify), sus populares y videos de YouTube. */
export async function openArtist(name) {
  const clean = (name || '').trim(); if (!clean) return;
  set({ artistPage: { name: clean, info: null, top: [], youtube: [], loading: true }, view: 'artist', npOpen: false });
  const sp = spotify.isConfigured && spotify.isLoggedIn;
  const info = sp ? await artistInfo(clean) : null;
  if (state.artistPage?.name !== clean) return;
  set({ artistPage: { ...state.artistPage, info } });
  const [top, yt] = await Promise.all([
    sp && info ? spotify.artistTopTracks(info).catch(() => []) : [],
    youtube.isConfigured ? youtube.search(info?.name || clean).catch(() => []) : [],
  ]);
  if (state.artistPage?.name !== clean) return;
  set({ artistPage: { ...state.artistPage, top, youtube: yt, loading: false } });
}

/** "Bardero$, C.R.O & Homer El Mero Mero" → los 3 (no corta en "x" ni "y": hay nombres como "Jesse y Joy") */
export const splitArtists = (a) => [...new Set((a || '').split(/\s*(?:,|&|\bfeat\.?|\bft\.|\bfeaturing)\s*/i).map((x) => x.trim()).filter(Boolean))];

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
