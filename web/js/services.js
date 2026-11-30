// Conexión con Spotify, YouTube, SoundCloud, letras y sugerencias.
// En la app de escritorio las peticiones pasan por el proceso principal (sin límites CORS).
import { prefs, primaryArtist, mergeKey, playLog, sleep } from './store.js';

const desk = window.mimusica || null;

export class ApiError extends Error {}

/** Spotify limita cuántas consultas acepta: las lecturas (GET) van de 2 en 2; reproducir/pausar no esperan. */
let spActive = 0; const spWait = [];
async function spSlot() { if (spActive < 2) { spActive++; return; } await new Promise((res) => spWait.push(res)); spActive++; }
function spFree() { spActive--; spWait.shift()?.(); }

/** fetch → JSON/texto (con freno y reintento para Spotify) */
async function request(url, opts = {}) {
  const isSp = url.startsWith('https://api.spotify.com/');
  const throttled = isSp && (opts.method || 'GET') === 'GET';
  for (let attempt = 0; ; attempt++) {
    if (throttled) await spSlot();
    try { return await requestOnce(url, opts); }
    catch (e) {
      // "Demasiadas consultas": esperamos lo que pide Spotify y reintentamos
      if (isSp && e.status === 429) {
        const maxWait = throttled ? 10 : 4;
        if (attempt >= 2 || e.retryAfter > maxWait) throw new ApiError(`Spotify pidió esperar un momento (muchas consultas seguidas). Intenta en ${e.retryAfter} s`);
        await sleep(e.retryAfter * 1000 + 300); continue;
      }
      throw e;
    } finally { if (throttled) spFree(); }
  }
}

async function requestOnce(url, opts = {}) {
  let r;
  try {
    if (desk?.fetch) r = await desk.fetch(url, { method: opts.method || 'GET', headers: opts.headers || {}, body: opts.body ?? null });
    else {
      const res = await fetch(url, opts);
      r = { ok: res.ok, status: res.status, text: await res.text(), retryAfter: res.headers.get('retry-after') };
    }
  } catch (e) { throw new ApiError('Sin conexión a internet'); }
  if (!r.ok) {
    let msg = r.text?.slice(0, 200) || '';
    try {
      const j = JSON.parse(r.text);
      msg = j.error?.message || j.error_description || (typeof j.error === 'string' ? j.error : '') || j.message || msg;
    } catch {}
    const err = new ApiError(`HTTP ${r.status}: ${msg}`);
    err.status = r.status;
    if (r.status === 429) err.retryAfter = Math.max(1, parseInt(r.retryAfter || '2', 10) || 2);
    throw err;
  }
  return r.text ? (() => { try { return JSON.parse(r.text); } catch { return r.text; } })() : {};
}

const qs = (o) => Object.entries(o).filter(([, v]) => v !== undefined && v !== null).map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(v)}`).join('&');

// ============================ SPOTIFY ============================

const SP_API = 'https://api.spotify.com/v1';
const SP_SCOPES = 'streaming user-read-email user-read-private user-read-playback-state user-modify-playback-state user-read-currently-playing user-top-read user-read-recently-played user-library-read playlist-read-private playlist-read-collaborative';

export const spotify = {
  get clientId() { return prefs.get('spClient', ''); },
  set clientId(v) { prefs.set('spClient', (v || '').trim()); },
  get isConfigured() { return !!this.clientId; },
  get isLoggedIn() { return !!prefs.get('spRefresh', ''); },
  redirectUri() { return `${location.origin}/callback`; },

  async login() {
    const bytes = crypto.getRandomValues(new Uint8Array(48));
    const verifier = b64url(bytes);
    prefs.set('spVerifier', verifier);
    const challenge = b64url(new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(verifier))));
    const url = 'https://accounts.spotify.com/authorize?' + qs({
      client_id: this.clientId, response_type: 'code', redirect_uri: this.redirectUri(),
      code_challenge_method: 'S256', code_challenge: challenge, scope: SP_SCOPES, show_dialog: 'true',
    });
    if (desk?.openAuth) desk.openAuth(url); else location.href = url;
  },

  /** Llamado al volver de Spotify (…/callback?code=…) */
  async handleRedirect() {
    const p = new URLSearchParams(location.search);
    if (!location.pathname.startsWith('/callback')) return false;
    history.replaceState(null, '', '/');
    if (p.get('error')) throw new ApiError('Spotify rechazó el acceso: ' + p.get('error'));
    const code = p.get('code'); if (!code) return false;
    const j = await request('https://accounts.spotify.com/api/token', {
      method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: qs({ grant_type: 'authorization_code', code, redirect_uri: this.redirectUri(), client_id: this.clientId, code_verifier: prefs.get('spVerifier', '') }),
    });
    this.saveTokens(j);
    return true;
  },

  saveTokens(j) {
    prefs.set('spAccess', j.access_token);
    if (j.refresh_token) prefs.set('spRefresh', j.refresh_token);
    prefs.set('spExp', Date.now() + (j.expires_in || 3600) * 1000 - 60000);
  },
  logout() { prefs.del('spAccess'); prefs.del('spRefresh'); prefs.del('spExp'); },

  async token() {
    if (!this.isLoggedIn) throw new ApiError('Inicia sesión en Spotify en Ajustes');
    if (Date.now() >= prefs.get('spExp', 0)) {
      const j = await request('https://accounts.spotify.com/api/token', {
        method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: qs({ grant_type: 'refresh_token', refresh_token: prefs.get('spRefresh', ''), client_id: this.clientId }),
      });
      this.saveTokens(j);
    }
    return prefs.get('spAccess', '');
  },

  async api(path, opts = {}) {
    const url = path.startsWith('http') ? path : SP_API + path;
    return request(url, { ...opts, headers: { Authorization: 'Bearer ' + await this.token(), 'Content-Type': 'application/json', ...(opts.headers || {}) } });
  },
  /** GET con límite; si Spotify rechaza el límite (modo desarrollo) reintenta sin él */
  async limited(path, limit) {
    const sep = path.includes('?') ? '&' : '?';
    try { return await this.api(`${path}${sep}limit=${limit}`); }
    catch (e) { if (/limit/i.test(e.message)) return this.api(path); throw e; }
  },
  async paged(path, max) {
    const first = await this.limited(path, 50);
    const out = [...(first.items || [])]; let next = first.next;
    while (next && out.length < max) { const j = await this.api(next); out.push(...(j.items || [])); next = j.next; }
    return { items: out.slice(0, max), total: first.total || 0 };
  },

  toTrack(t) {
    if (!t?.uri || !t.uri.startsWith('spotify:track:')) return null;
    const imgs = t.album?.images || [];
    return {
      source: 'SPOTIFY', ref: t.uri, title: t.name, artist: (t.artists || []).map((a) => a.name).join(', '),
      artwork: (imgs[1] || imgs[0])?.url || null, artworkHd: imgs[0]?.url || null, durationMs: t.duration_ms || 0,
    };
  },

  async search(q) {
    const j = await this.limited(`/search?${qs({ q, type: 'track' })}`, 10);
    return (j.tracks?.items || []).map((t) => this.toTrack(t)).filter(Boolean);
  },
  async quick(q) {
    const j = await this.limited(`/search?${qs({ q, type: 'artist,track' })}`, 4);
    const artists = (j.artists?.items || []).slice(0, 2).map((a) => ({ name: a.name, image: a.images?.at(-1)?.url || null }));
    const tracks = (j.tracks?.items || []).map((t) => this.toTrack(t)).filter(Boolean).slice(0, 3);
    return { artists, tracks };
  },
  async track(id) { return this.toTrack(await this.api(`/tracks/${id}`)); },
  async topArtists() { return ((await this.limited('/me/top/artists?time_range=medium_term', 10)).items || []).map((a) => ({ name: a.name, genres: a.genres || [] })); },
  async recentlyPlayed() {
    const seen = new Set();
    return ((await this.limited('/me/player/recently-played', 20)).items || []).map((i) => this.toTrack(i.track)).filter((t) => t && !seen.has(t.ref) && seen.add(t.ref));
  },
  artistOf(a) { return a ? { name: a.name, genres: a.genres || [], image: a.images?.[0]?.url || null, id: a.id || null, followers: a.followers?.total || 0 } : null; },
  async findArtist(name) { return this.artistOf((await this.limited(`/search?${qs({ q: name, type: 'artist' })}`, 1)).artists?.items?.[0]); },
  /** Las más populares de un artista (si Spotify no da ese dato, se buscan por su nombre). */
  async artistTopTracks(a) {
    let top = [];
    if (a?.id) try { top = ((await this.api(`/artists/${a.id}/top-tracks?market=from_token`)).tracks || []).map((t) => this.toTrack(t)).filter(Boolean); } catch {}
    return top.length ? top : this.search(`artist:"${a.name}"`).catch(() => []);
  },
  /** Tus canciones más escuchadas: short_term (≈4 semanas) · long_term (años) */
  async topTracks(range) { return ((await this.limited(`/me/top/tracks?time_range=${range}`, 30)).items || []).map((t) => this.toTrack(t)).filter(Boolean); },
  async likedCount() { return (await this.limited('/me/tracks', 1)).total || 0; },
  async likedTracks(max = 600) { return (await this.paged('/me/tracks', max)).items.map((i) => this.toTrack(i.track)).filter(Boolean); },
  async myPlaylists() {
    return (await this.paged('/me/playlists', 200)).items.filter(Boolean).map((p) => ({
      source: 'SPOTIFY', id: p.id, name: p.name, image: p.images?.[0]?.url || null, count: p.tracks?.total ?? p.items?.total ?? 0,
    }));
  },
  async playlistTracks(id) {
    let r;
    try { r = await this.paged(`/playlists/${id}/items`, 600); } catch { r = await this.paged(`/playlists/${id}/tracks`, 600); }
    return r.items.map((i) => this.toTrack(i.item || i.track)).filter(Boolean);
  },

  // ---- reproducción: controla la app de Spotify de esta PC (Spotify Connect) ----
  async devices() { return (await this.api('/me/player/devices')).devices || []; },
  pickDevice(list) {
    const host = (desk?.hostname || '').toLowerCase();
    return list.find((d) => d.type === 'Computer' && host && d.name.toLowerCase() === host)
      || list.find((d) => d.type === 'Computer' && d.is_active)
      || list.find((d) => d.type === 'Computer')
      || list.find((d) => d.is_active) || null;
  },
  async deviceId() {
    let d = this.pickDevice(await this.devices());
    if (d && d.type === 'Computer') return d.id;
    // Abrir la app de Spotify de la PC y esperar a que aparezca
    if (desk?.openSpotify) {
      desk.openSpotify();
      for (let i = 0; i < 15; i++) {
        await sleep(1000);
        const nd = this.pickDevice(await this.devices());
        if (nd?.type === 'Computer') { setTimeout(() => desk.focus?.(), 600); return nd.id; }
      }
    }
    if (d) return d.id;
    throw new ApiError('No encuentro la app de Spotify. Instálala en tu PC (spotify.com/download), ábrela una vez y vuelve a intentarlo');
  },
  /** Reproduce en un dispositivo concreto (el reproductor de Spotify dentro de Mi Música). */
  async playOn(deviceId, uri, positionMs = 0) {
    const go = () => this.api(`/me/player/play?device_id=${deviceId}`, { method: 'PUT', body: JSON.stringify({ uris: [uri], position_ms: Math.max(0, Math.round(positionMs)) }) });
    try { await go(); } catch (e) {
      if (!/404/.test(e.message)) throw e;
      await this.api('/me/player', { method: 'PUT', body: JSON.stringify({ device_ids: [deviceId], play: false }) }).catch(() => {});
      await sleep(800); await go();
    }
  },
  async play(uri) {
    const id = await this.deviceId();
    await this.api(`/me/player/play?device_id=${id}`, { method: 'PUT', body: JSON.stringify({ uris: [uri] }) });
  },
  pause() { return this.api('/me/player/pause', { method: 'PUT' }); },
  resume() { return this.api('/me/player/play', { method: 'PUT' }); },
  seek(ms) { return this.api(`/me/player/seek?position_ms=${Math.round(ms)}`, { method: 'PUT' }); },
  volume(v) { return this.api(`/me/player/volume?volume_percent=${Math.round(v)}`, { method: 'PUT' }); },
  async state() {
    const j = await this.api('/me/player');
    if (!j || typeof j !== 'object' || !j.item) return null;
    return { uri: j.item.uri, playing: !!j.is_playing, progressMs: j.progress_ms || 0, durationMs: j.item.duration_ms || 0 };
  },
};

function b64url(bytes) { return btoa(String.fromCharCode(...bytes)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, ''); }

// ============================ YOUTUBE ============================

const unescape = (s) => { const d = document.createElement('textarea'); d.innerHTML = s || ''; return d.value; };

export const youtube = {
  get key() { return prefs.get('ytKey', ''); },
  set key(v) { prefs.set('ytKey', (v || '').trim()); },
  get isConfigured() { return !!this.key; },

  toTrack(id, s) {
    return {
      source: 'YOUTUBE', ref: id, title: unescape(s.title), artist: unescape(s.channelTitle || s.videoOwnerChannelTitle || '').replace(/ - Topic$/, ''),
      artwork: s.thumbnails?.medium?.url || `https://i.ytimg.com/vi/${id}/mqdefault.jpg`, artworkHd: `https://i.ytimg.com/vi/${id}/hq720.jpg`, durationMs: 0,
    };
  },
  async search(q) {
    const j = await request('https://www.googleapis.com/youtube/v3/search?' + qs({ part: 'snippet', type: 'video', videoCategoryId: 10, videoEmbeddable: 'true', maxResults: 20, q, key: this.key }));
    return (j.items || []).filter((i) => i.id?.videoId).map((i) => this.toTrack(i.id.videoId, i.snippet));
  },
  async trending(region) {
    const j = await request('https://www.googleapis.com/youtube/v3/videos?' + qs({ part: 'snippet', chart: 'mostPopular', videoCategoryId: 10, regionCode: region, maxResults: 20, key: this.key }));
    return (j.items || []).map((v) => this.toTrack(v.id, v.snippet));
  },
  async fromId(id) {
    try {
      const j = await request('https://www.youtube.com/oembed?' + qs({ format: 'json', url: `https://www.youtube.com/watch?v=${id}` }));
      return { source: 'YOUTUBE', ref: id, title: j.title || 'Video de YouTube', artist: (j.author_name || '').replace(/ - Topic$/, ''),
        artwork: `https://i.ytimg.com/vi/${id}/mqdefault.jpg`, artworkHd: `https://i.ytimg.com/vi/${id}/hq720.jpg`, durationMs: 0 };
    } catch { return { source: 'YOUTUBE', ref: id, title: 'Video de YouTube', artist: '', artwork: `https://i.ytimg.com/vi/${id}/mqdefault.jpg`, durationMs: 0 }; }
  },
};

// ============================ SOUNDCLOUD ============================

export const soundcloud = {
  get clientId() { return prefs.get('scClient', ''); },
  set clientId(v) { prefs.set('scClient', (v || '').trim()); prefs.del('scToken'); },
  get secret() { return prefs.get('scSecret', ''); },
  set secret(v) { prefs.set('scSecret', (v || '').trim()); prefs.del('scToken'); },
  get isConfigured() { return !!(this.clientId && this.secret); },
  async token() {
    if (!prefs.get('scToken', '') || Date.now() >= prefs.get('scExp', 0)) {
      const j = await request('https://secure.soundcloud.com/oauth/token', {
        method: 'POST',
        headers: { Authorization: 'Basic ' + btoa(`${this.clientId}:${this.secret}`), 'Content-Type': 'application/x-www-form-urlencoded', Accept: 'application/json' },
        body: 'grant_type=client_credentials',
      });
      prefs.set('scToken', j.access_token); prefs.set('scExp', Date.now() + (j.expires_in || 3600) * 1000 - 60000);
    }
    return prefs.get('scToken', '');
  },
  parse(arr) {
    const list = Array.isArray(arr) ? arr : (arr?.collection || []);
    return list.filter((t) => t.permalink_url).map((t) => ({
      source: 'SOUNDCLOUD', ref: t.permalink_url, title: t.title, artist: t.user?.username || '',
      artwork: (t.artwork_url || t.user?.avatar_url || '').replace('-large.', '-t300x300.') || null, durationMs: t.duration || 0, apiId: String(t.id || ''),
    }));
  },
  async search(q) {
    return this.parse(await request('https://api.soundcloud.com/tracks?' + qs({ q, limit: 20, access: 'playable' }), { headers: { Authorization: 'OAuth ' + await this.token(), Accept: 'application/json' } }));
  },
  async related(id) {
    return this.parse(await request(`https://api.soundcloud.com/tracks/${id}/related?limit=12&access=playable`, { headers: { Authorization: 'OAuth ' + await this.token(), Accept: 'application/json' } }));
  },
  async fromUrl(link) {
    try {
      const j = await request('https://soundcloud.com/oembed?' + qs({ format: 'json', url: link }));
      return { source: 'SOUNDCLOUD', ref: link, title: (j.title || 'SoundCloud').replace(` by ${j.author_name}`, ''), artist: j.author_name || '', artwork: j.thumbnail_url || null, durationMs: 0 };
    } catch {
      const slug = link.split('/').filter(Boolean).pop() || 'SoundCloud';
      return { source: 'SOUNDCLOUD', ref: link, title: slug.replace(/-/g, ' '), artist: '', artwork: null, durationMs: 0 };
    }
  },
};

// ============================ LETRAS (LRCLIB) ============================

const lyricsCache = new Map();
export async function getLyrics(t, durationMs) {
  if (lyricsCache.has(t.ref)) return lyricsCache.get(t.ref);
  let title = t.title;
  if (t.source !== 'SPOTIFY' && title.includes(' - ')) title = title.slice(title.indexOf(' - ') + 3);
  if (t.source === 'SPOTIFY' && title.includes(' - ')) title = title.slice(0, title.indexOf(' - '));
  title = title.replace(/\([^)]*\)|\[[^\]]*]/g, ' ').replace(/\s(ft|feat|featuring)\.?\s.*$/i, ' ')
    .replace(/\b(official|oficial|video|videoclip|lyrics?|letra|audio|visualizer|hd|4k)\b/gi, ' ').replace(/[|•].*$/, ' ').replace(/\s+/g, ' ').trim();
  const artist = primaryArtist(t);
  const sec = (durationMs || 0) / 1000;
  const tryOne = async (params, strict) => {
    let list;
    try { list = await request('https://lrclib.net/api/search?' + qs(params), { headers: { 'Lrclib-Client': 'MiMusica PC 1.0' } }); } catch { return null; }
    if (!Array.isArray(list) || !list.length) return null;
    const diff = (j) => sec > 0 ? Math.abs((j.duration || 0) - sec) : 0;
    const cand = list.filter((j) => !strict || sec <= 0 || diff(j) < 4)
      .sort((a, b) => (!a.syncedLyrics - !b.syncedLyrics) || (diff(a) - diff(b)));
    const best = cand.find((j) => sec <= 0 || diff(j) < 15);
    if (!best) return null;
    return { synced: best.syncedLyrics ? parseLrc(best.syncedLyrics) : [], plain: best.plainLyrics || null, instrumental: !!best.instrumental };
  };
  const res = (await tryOne({ track_name: title, artist_name: artist })) || (await tryOne({ q: `${artist} ${title}` })) || (await tryOne({ q: title }, true));
  lyricsCache.set(t.ref, res);
  return res;
}

function parseLrc(lrc) {
  const out = [];
  for (const line of lrc.split('\n')) {
    const tags = [...line.matchAll(/\[(\d+):(\d+(?:\.\d+)?)]/g)];
    if (!tags.length) continue;
    const text = line.slice(tags.at(-1).index + tags.at(-1)[0].length).trim();
    for (const m of tags) out.push({ timeMs: Math.round((+m[1] * 60 + +m[2]) * 1000), text });
  }
  return out.sort((a, b) => a.timeMs - b.timeMs);
}

// ============================ SUGERENCIAS ============================

export async function suggestQueries(q) {
  try {
    const j = await request('https://suggestqueries.google.com/complete/search?' + qs({ client: 'firefox', ds: 'yt', hl: navigator.language?.slice(0, 2) || 'es', ie: 'utf-8', oe: 'utf-8', q }));
    return Array.isArray(j?.[1]) ? j[1].filter(Boolean) : [];
  } catch { return []; }
}

// ============================ RECOMENDACIONES Y AUTOPLAY ============================

/** Géneros y momentos que rotan cada día en "Para ti" (título → búsqueda en Spotify). */
const MOODS = [
  ['Corridos tumbados', 'genre:"corrido"'], ['Reggaetón', 'genre:"reggaeton"'], ['Trap latino', 'genre:"trap latino"'],
  ['Regional mexicano', 'genre:"musica mexicana"'], ['Pop en español', 'genre:"latin pop"'], ['Rock en español', 'genre:"rock en espanol"'],
  ['R&B', 'genre:"r&b"'], ['Rap en español', 'genre:"rap latina"'], ['Banda', 'genre:"banda"'], ['Cumbia', 'genre:"cumbia"'],
  ['Para relajarte', 'genre:"lo-fi"'], ['Para entrenar', 'workout'], ['Fiesta', 'genre:"dance pop"'], ['Pop', 'genre:"pop"'],
  ['Hip hop', 'genre:"hip hop"'], ['Sad', 'sad'], ['Indie', 'genre:"indie"'], ['Electrónica', 'genre:"edm"'],
];

const spReady = () => spotify.isConfigured && spotify.isLoggedIn;

async function byArtist(a) {
  try { if (spReady()) return await spotify.search(`artist:"${a}"`); if (youtube.isConfigured) return await youtube.search(a); } catch {}
  return [];
}
const shuffled = (a) => a.map((x) => [Math.random(), x]).sort((p, q) => p[0] - q[0]).map((p) => p[1]);

export async function autoplayFor(seed, exclude) {
  const artist = primaryArtist(seed);
  const [same, genre, related, favs] = await Promise.all([
    artist ? byArtist(artist).then(shuffled) : [],
    (async () => {
      if (!spReady() || !artist) return [];
      try {
        const g = (await spotify.findArtist(artist))?.genres?.slice(0, 2) || [];
        const lists = await Promise.all(g.map((x) => spotify.search(`genre:"${x}"`).catch(() => [])));
        return shuffled(lists.flat().filter((t) => primaryArtist(t).toLowerCase() !== artist.toLowerCase()));
      } catch { return []; }
    })(),
    seed.source === 'SOUNDCLOUD' && seed.apiId && soundcloud.isConfigured ? soundcloud.related(seed.apiId).catch(() => []) : [],
    (async () => {
      const fav = shuffled(playLog.topArtists(8).filter((a) => a.toLowerCase() !== artist.toLowerCase())).slice(0, 2);
      return (await Promise.all(fav.map((a) => byArtist(a).then((l) => shuffled(l).slice(0, 3))))).flat();
    })(),
  ]);
  const pools = [related, genre, same, favs];
  const seen = new Set(exclude); const out = [];
  for (let round = 0; out.length < 10 && pools.some((p) => p.length > round); round++) {
    for (const p of pools) { const t = p[round]; if (t && !seen.has(mergeKey(t))) { seen.add(mergeKey(t)); out.push(t); } if (out.length >= 10) break; }
  }
  return out;
}

export async function buildRecs() {
  const sp = spReady(); const yt = youtube.isConfigured;
  const played = playLog.playedKeys();
  let needsRelogin = false;
  const spTop = sp ? await spotify.topArtists().catch((e) => { if (/403/.test(e.message)) needsRelogin = true; return []; }) : [];
  const spRecentP = sp ? spotify.recentlyPlayed().catch(() => []) : Promise.resolve([]);
  const artists = [...new Set([...playLog.topArtists(5), ...spTop.map((a) => a.name)].map((a) => a))].filter((a, i, arr) => arr.findIndex((b) => b.toLowerCase() === a.toLowerCase()) === i).slice(0, 3);
  const keys = new Set(artists.map((a) => a.toLowerCase()));
  const fresh = (l) => l.filter((t) => !played.has(mergeKey(t)));
  const [more, genres, scRel, trend, spRecent] = await Promise.all([
    Promise.all(artists.map(async (a) => ({ id: 'more-' + a, title: `Más de ${a}`, subtitle: 'Porque lo escuchas seguido', tracks: fresh(await byArtist(a)).slice(0, 12) }))),
    (async () => {
      if (!sp || !artists.length) return [];
      const gl = [...spTop.flatMap((a) => a.genres), ...((await spotify.findArtist(artists[0]).catch(() => null))?.genres || [])];
      const count = gl.reduce((m, g) => m.set(g, (m.get(g) || 0) + 1), new Map());
      const top = [...count.entries()].sort((a, b) => b[1] - a[1]).map((x) => x[0]).slice(0, 2);
      return Promise.all(top.map(async (g) => ({ id: 'genre-' + g, title: `Descubre: ${g[0].toUpperCase() + g.slice(1)}`, subtitle: 'Artistas nuevos de un género que te gusta',
        tracks: fresh((await spotify.search(`genre:"${g}"`).catch(() => [])).filter((t) => !keys.has(primaryArtist(t).toLowerCase()))) })));
    })(),
    (async () => {
      const last = playLog.lastOf('SOUNDCLOUD');
      if (!soundcloud.isConfigured || !last?.apiId) return null;
      return { id: 'sc-related', title: `Parecido a ${last.title}`, subtitle: 'En SoundCloud', tracks: fresh(await soundcloud.related(last.apiId).catch(() => [])) };
    })(),
    (async () => {
      if (!yt) return null;
      const region = (navigator.language || 'es-MX').split('-')[1] || 'MX';
      const list = await youtube.trending(region).catch(() => youtube.trending('US').catch(() => []));
      return { id: 'trending', title: 'Tendencias en YouTube', subtitle: 'Lo más escuchado ahora en tu país', tracks: list };
    })(),
    spRecentP,
  ]);
  // Tus favoritas, tus me gusta, lo nuevo y géneros/momentos que rotan cada día
  const day = Math.floor(Date.now() / 86400000);
  const seeded = (arr) => { let x = day * 9301 + 49297; return arr.map((v) => { x = (x * 9301 + 49297) % 233280; return [x, v]; }).sort((a, b) => a[0] - b[0]).map((p) => p[1]); };
  const yourGenres = (() => { const c = new Map(); spTop.flatMap((a) => a.genres).forEach((g) => c.set(g, (c.get(g) || 0) + 1)); return [...c.entries()].sort((a, b) => b[1] - a[1]).map((x) => x[0]); })();
  const [topShort, topLong, likes, moods, newRel, trendUS] = await Promise.all([
    sp ? spotify.topTracks('short_term').catch(() => []) : [],
    sp ? spotify.topTracks('long_term').catch(() => []) : [],
    sp ? spotify.likedTracks(100).then((l) => shuffled(l).slice(0, 20)).catch(() => []) : [],
    sp ? Promise.all([...yourGenres.slice(2, 3).map((g) => [g[0].toUpperCase() + g.slice(1), `genre:"${g}"`]), ...seeded(MOODS).slice(0, 3)].slice(0, 4)
      .map(async ([title, q]) => ({ id: 'mood-' + title, title, subtitle: 'Para hoy', tracks: seeded(await spotify.search(q).catch(() => [])) }))) : [],
    (async () => {
      if (!sp) return null;
      const year = new Date().getFullYear(); const g = yourGenres[0];
      const list = await spotify.search(g ? `year:${year} genre:"${g}"` : `year:${year}`).catch(() => []);
      return { id: 'new', title: `Lo nuevo de ${year}`, subtitle: 'Estrenos de este año' + (g ? ` · ${g}` : ''), tracks: fresh(list) };
    })(),
    (async () => {
      const region = (navigator.language || 'es-MX').split('-')[1] || 'MX';
      if (!yt || region === 'US') return null;
      return { id: 'trending-us', title: 'Tendencias en EE. UU.', subtitle: 'Lo más escuchado en Estados Unidos', tracks: await youtube.trending('US').catch(() => []) };
    })(),
  ]);
  const out = [];
  const mine = playLog.recent(15);
  if (mine.length) out.push({ id: 'recent', title: 'Escuchado recientemente', subtitle: 'En Mi Música', tracks: mine });
  const spr = spRecent.filter((r) => !mine.some((m) => m.ref === r.ref));
  if (spr.length) out.push({ id: 'sp-recent', title: 'Reciente en Spotify', subtitle: 'Lo último que pusiste en Spotify', tracks: spr });
  if (topShort.length) out.push({ id: 'fav-month', title: 'Tus favoritas del mes', subtitle: 'Lo que más has escuchado últimamente', tracks: topShort });
  const reps = playLog.mostPlayed(20);
  if (reps.length >= 3) out.push({ id: 'most-played', title: 'Tus repetidas', subtitle: 'Las que más pones en Mi Música', tracks: reps });
  const mix = shuffled(more.flatMap((m) => m.tracks.slice(0, 5)));
  if (mix.length >= 6) out.push({ id: 'mix', title: 'Mezcla para ti', subtitle: 'Tus artistas, revueltos', tracks: mix });
  if (more[0]) out.push(more[0]); if (newRel) out.push(newRel); if (genres[0]) out.push(genres[0]); if (moods[0]) out.push(moods[0]);
  if (likes.length >= 3) out.push({ id: 'likes', title: 'De tus me gusta', subtitle: 'Para volver a escucharlas', tracks: likes });
  if (scRel) out.push(scRel);
  if (more[1]) out.push(more[1]); if (moods[1]) out.push(moods[1]); if (trend) out.push(trend);
  if (topLong.length) out.push({ id: 'classics', title: 'Tus clásicas', subtitle: 'Las que llevas años escuchando', tracks: topLong });
  if (genres[1]) out.push(genres[1]); if (moods[2]) out.push(moods[2]);
  const forgot = playLog.forgotten(15);
  if (forgot.length >= 3) out.push({ id: 'forgotten', title: 'Hace mucho no las pones', subtitle: 'Tus favoritas de antes', tracks: forgot });
  out.push(...more.slice(2)); out.push(...moods.slice(3)); if (trendUS) out.push(trendUS);
  const seen = new Set();
  const PERSONAL = new Set(['recent', 'sp-recent', 'fav-month', 'most-played', 'likes', 'classics', 'forgotten']);
  const final = out.map((s) => PERSONAL.has(s.id) ? s : { ...s, tracks: s.tracks.filter((t) => { const k = mergeKey(t); if (seen.has(k)) return false; seen.add(k); return true; }).slice(0, 15) })
    .filter((s) => s.tracks.length >= 3);
  return { sections: final, needsRelogin };
}
