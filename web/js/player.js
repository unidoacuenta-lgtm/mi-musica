// Reproductor: cola, aleatorio/repetir/autoplay y los tres motores (Spotify, YouTube, SoundCloud)
import { state, set, current, prefs, playLog, mergeKey, toast } from './store.js';
import { spotify, youtube, soundcloud, getLyrics, autoplayFor, ApiError } from './services.js';
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

let yt = null, ytReady = false, ytPending = null, ytWatch = null;
let sc = null, scFrame = null, scLastProgress = 0;
let spPoll = null, spBase = 0, spStamp = 0, spLastPos = 0, spLastDur = 0;
let errorStreak = 0, unshuffled = null, autoplayJob = null;
// Reproductor oficial de Spotify DENTRO de Mi Música (no abre la app de Spotify)
let sdk = null, sdkDevice = null, sdkState = 'off', viaSdk = false, sdkConfirmed = false, sdkWatch = null, sdkRejected = false;

const loadScript = (src) => new Promise((ok, fail) => { const s = document.createElement('script'); s.src = src; s.onload = ok; s.onerror = fail; document.head.appendChild(s); });

// ======================= INICIO =======================

export function initPlayers() {
  window.onYouTubeIframeAPIReady = () => {
    yt = new YT.Player('yt-player', {
      width: '100%', height: '100%',
      playerVars: { autoplay: 1, controls: 0, rel: 0, playsinline: 1, iv_load_policy: 3, fs: 0, cc_load_policy: 0, disablekb: 1, origin: location.origin },
      events: {
        onReady: () => { ytReady = true; yt.setVolume(state.volume); if (ytPending) { yt.loadVideoById(ytPending); ytPending = null; } },
        onStateChange: (e) => onYtState(e.data),
        onError: (e) => onYtError(e.data),
      },
    });
  };
  loadScript('https://www.youtube.com/iframe_api').catch(() => toast('No se pudo cargar YouTube (¿sin internet?)'));
  loadScript('https://w.soundcloud.com/player/api.js').catch(() => {});
  initSpotifySdk();

  // Barra de progreso fluida entre avisos
  setInterval(() => {
    const t = current(); if (!t) return;
    if (t.source === 'YOUTUBE' && ytReady && state.playing) {
      state.positionMs = (yt.getCurrentTime?.() || 0) * 1000;
      const d = (yt.getDuration?.() || 0) * 1000; if (d > 0) state.durationMs = d;
    } else if (t.source === 'SPOTIFY' && state.playing) {
      const p = spBase + (performance.now() - spStamp);
      state.positionMs = state.durationMs > 0 ? Math.min(p, state.durationMs) : p;
    }
  }, 250);

  // Teclas de música del teclado / controles de Windows
  if ('mediaSession' in navigator) {
    const ms = navigator.mediaSession;
    ms.setActionHandler('play', () => { if (!state.playing) togglePlay(); });
    ms.setActionHandler('pause', () => { if (state.playing) togglePlay(); });
    ms.setActionHandler('nexttrack', () => next());
    ms.setActionHandler('previoustrack', () => previous());
    try { ms.setActionHandler('seekto', (d) => seek(d.seekTime * 1000)); } catch {}
  }
}

function updateMediaSession() {
  const t = current();
  if (!('mediaSession' in navigator) || !t) return;
  navigator.mediaSession.metadata = new MediaMetadata({
    title: t.title, artist: t.artist, album: 'Mi Música',
    artwork: t.artwork ? [{ src: t.artworkHd || t.artwork, sizes: '512x512' }] : [],
  });
}

// ======================= COLA =======================

export function playNow(t) {
  const at = state.index < 0 ? 0 : state.index + 1;
  state.queue.splice(at, 0, t);
  if (unshuffled) unshuffled.push(t);
  playIndex(at);
}

/** Desde "Para ti": suena esa canción y después música con la misma vibra (no el resto de la fila). */
export function playVibe(t) {
  stopAll(); unshuffled = null; autoplayJob = null;
  state.autoplayRefs = new Set();
  state.queue = [t]; state.index = -1;
  playIndex(0);
  fetchAutoplay(true);
}

export function addToQueue(t) {
  state.queue.push(t); if (unshuffled) unshuffled.push(t);
  toast(`Añadida a la cola: ${t.title}`);
  if (state.index < 0) playIndex(state.queue.length - 1); else set({ queue: [...state.queue] });
}

export function playAll(list, start = 0, shuffled = null) {
  if (!list.length) return;
  stopAll();
  if (shuffled !== null && shuffled !== state.shuffle) { state.shuffle = shuffled; prefs.set('shuffle', shuffled); }
  state.autoplayRefs = new Set();
  const items = [...list];
  if (state.shuffle) {
    unshuffled = items;
    const first = shuffled === true ? items[Math.floor(Math.random() * items.length)] : items[Math.max(0, Math.min(start, items.length - 1))];
    const rest = items.filter((x) => x !== first).sort(() => Math.random() - 0.5);
    state.queue = [first, ...rest]; state.index = -1; playIndex(0);
  } else {
    unshuffled = null; state.queue = items; state.index = -1; playIndex(Math.max(0, Math.min(start, items.length - 1)));
  }
}

export function toggleShuffle() {
  const on = !state.shuffle; state.shuffle = on; prefs.set('shuffle', on);
  if (on) {
    unshuffled = [...state.queue];
    const head = state.queue.slice(0, state.index + 1);
    const rest = state.queue.slice(state.index + 1).sort(() => Math.random() - 0.5);
    state.queue = [...head, ...rest];
    toast('Aleatorio activado');
  } else {
    if (unshuffled) {
      const cur = current(); const now = state.queue;
      const ordered = [...unshuffled.filter((x) => now.includes(x)), ...now.filter((x) => !unshuffled.includes(x))];
      state.queue = ordered; state.index = cur ? ordered.indexOf(cur) : -1;
    }
    unshuffled = null; toast('Aleatorio desactivado');
  }
  set({ queue: [...state.queue] });
}

export function cycleRepeat() {
  const r = { OFF: 'ALL', ALL: 'ONE', ONE: 'OFF' }[state.repeat];
  prefs.set('repeat', r); set({ repeat: r });
  toast({ OFF: 'Repetir desactivado', ALL: 'Repetir toda la cola', ONE: 'Repetir esta canción' }[r]);
}

export function toggleAutoplay() {
  const on = !state.autoplay; prefs.set('autoplay', on); set({ autoplay: on });
  toast(on ? 'Autoplay activado: al terminar la cola seguirá con canciones parecidas' : 'Autoplay desactivado');
  if (on) prefetchAutoplay();
}

export function removeFromQueue(i) {
  const t = state.queue[i]; if (!t) return;
  if (unshuffled) unshuffled = unshuffled.filter((x) => x !== t);
  if (i === state.index) {
    stopAll(); state.queue.splice(i, 1);
    if (!state.queue.length) { state.index = -1; set({ playing: false, queue: [] }); }
    else playIndex(Math.min(i, state.queue.length - 1));
  } else {
    state.queue.splice(i, 1); if (i < state.index) state.index--;
    set({ queue: [...state.queue] });
  }
}

export function clearQueue() {
  stopAll(); unshuffled = null; autoplayJob = null;
  set({ queue: [], index: -1, playing: false, positionMs: 0, durationMs: 0, autoplayRefs: new Set() });
}

export async function next() {
  if (state.index + 1 < state.queue.length) return playIndex(state.index + 1);
  if (state.repeat !== 'OFF' && state.queue.length) {
    if (state.shuffle) state.queue.sort(() => Math.random() - 0.5);
    return playIndex(0);
  }
  if ((state.autoplay || autoplayJob) && current()) {
    set({ busy: true });
    await fetchAutoplay();
    set({ busy: false });
    if (state.index + 1 < state.queue.length) return playIndex(state.index + 1);
    toast('No encontré más canciones para seguir');
  }
  set({ playing: false });
}

function onTrackEnded() { if (state.repeat === 'ONE') playIndex(state.index); else next(); }

function skipAfterError() {
  errorStreak++;
  if (errorStreak >= Math.max(1, state.queue.length)) { errorStreak = 0; set({ playing: false }); return; }
  if (state.index + 1 < state.queue.length || state.repeat === 'ALL') next(); else set({ playing: false });
}

/** La canción anterior de la cola (no regresar al inicio de la actual). */
export function previousTrack() { if (state.index > 0) playIndex(state.index - 1); else seek(0); }

export function previous() {
  if (state.positionMs > 3000 || state.index <= 0) seek(0); else playIndex(state.index - 1);
}

function prefetchAutoplay() {
  if (!state.autoplay || state.repeat !== 'OFF' || state.index < 0 || state.index < state.queue.length - 1) return;
  fetchAutoplay();
}

function fetchAutoplay(force = false) {
  if (autoplayJob) return autoplayJob;
  const seed = current(); if (!seed) return Promise.resolve();
  const exclude = new Set([...state.queue.map(mergeKey), ...playLog.recentKeys(60)]);
  autoplayJob = (async () => {
    let list = await autoplayFor(seed, exclude).catch(() => []);
    if (!list.length) { await sleep(2500); list = await autoplayFor(seed, exclude).catch(() => []); }
    // Respaldo: canciones de "Para ti" que no hayan sonado
    if (!list.length) {
      const seen = new Set();
      list = state.recs.filter((x) => x.id !== 'recent').flatMap((x) => x.tracks)
        .filter((t) => { const k = mergeKey(t); if (exclude.has(k) || seen.has(k)) return false; seen.add(k); return true; })
        .sort(() => Math.random() - 0.5).slice(0, 10);
    }
    return list;
  })().then((list) => {
    if (list.length && (state.autoplay || force)) {
      state.queue.push(...list); list.forEach((t) => state.autoplayRefs.add(t.ref));
      if (unshuffled) unshuffled.push(...list);
      set({ queue: [...state.queue] });
    }
  }).catch(() => {}).finally(() => { autoplayJob = null; });
  return autoplayJob;
}

// ======================= REPRODUCCIÓN =======================

// Vigila que la canción avance aunque el reproductor no avise que terminó
let endWatch = null, userPaused = false;
function watchEnd(ref) {
  clearInterval(endWatch);
  let atEnd = 0;
  endWatch = setInterval(() => {
    if (current()?.ref !== ref) { clearInterval(endWatch); return; }
    if (userPaused || state.busy) { atEnd = 0; return; }
    const d = state.durationMs;
    atEnd = d > 0 && state.positionMs >= d - 1500 ? atEnd + 1 : 0;
    if (atEnd >= 3) { clearInterval(endWatch); onTrackEnded(); }
  }, 2000);
}

export function playIndex(i) {
  const t = state.queue[i]; if (!t) return;
  const prev = current();
  userPaused = false; watchEnd(t.ref);
  state.index = i;
  set({ index: i, positionMs: 0, durationMs: t.durationMs || 0, playing: false, queue: [...state.queue] });
  playLog.add(t);
  prefetchAutoplay();
  if (prev && prev.source !== t.source) stopSource(prev.source);
  clearInterval(spPoll); clearTimeout(ytWatch);
  providers[t.source].play(t);
  updateMediaSession();
  if (state.showLyrics || state.npOpen) loadLyrics();
}

export function togglePlay() {
  const t = current(); if (!t) return;
  const p = providers[t.source];
  if (state.playing) { userPaused = true; p.pause(); } else { userPaused = false; p.resume(); }
}

export function seek(ms) {
  const t = current(); if (!t) return;
  state.positionMs = ms;
  providers[t.source].seek(ms);
}

let volTimer = null;
export function setVolume(v) {
  v = Math.max(0, Math.min(100, Math.round(v)));
  state.volume = v; prefs.set('volume', v);
  if (ytReady) yt.setVolume(v);
  if (sc) sc.setVolume(v);
  if (sdk) sdk.setVolume(v / 100).catch?.(() => {});
  if (current()?.source === 'SPOTIFY' && !viaSdk) { clearTimeout(volTimer); volTimer = setTimeout(() => spotify.volume(v).catch(() => {}), 250); }
}

function stopSource(src) { providers[src].stop(); }
function stopAll() { const t = current(); if (t) stopSource(t.source); }

// ---- Spotify ----
// 1º el reproductor oficial dentro de Mi Música (Web Playback SDK) · 2º si no se puede, la app de Spotify de la PC
export function initSpotifySdk() {
  if (!spotify.isConfigured || !spotify.isLoggedIn || !prefs.get('spInApp', true)) return;
  if (sdkState === 'loading' || sdkState === 'ready') return;
  sdkState = 'loading'; set({ spotifySdk: 'loading' });
  const fail = (msg, relogin = false) => {
    sdkState = 'failed'; sdkDevice = null;
    set({ spotifySdk: 'failed', spotifySdkError: msg, ...(relogin ? { spotifyNeedsRelogin: true } : {}) });
  };
  window.onSpotifyWebPlaybackSDKReady = () => {
    sdk = new Spotify.Player({
      name: window.mimusica ? 'Mi Música (PC)' : 'Mi Música',
      getOAuthToken: (cb) => { spotify.token().then(cb).catch(() => {}); },
      volume: state.volume / 100,
    });
    sdk.addListener('ready', ({ device_id }) => { sdkDevice = device_id; sdkState = 'ready'; set({ spotifySdk: 'ready', spotifySdkError: null }); });
    sdk.addListener('not_ready', () => { sdkDevice = null; });
    sdk.addListener('initialization_error', ({ message }) => fail('Este equipo no puede reproducir Spotify dentro de la app (' + message + '). Se usará la app de Spotify'));
    sdk.addListener('authentication_error', () => fail('Vuelve a iniciar sesión en Spotify (Ajustes) para dar el permiso de reproducir dentro de Mi Música', true));
    sdk.addListener('account_error', () => fail('Reproducir dentro de Mi Música requiere Spotify Premium'));
    sdk.addListener('playback_error', ({ message }) => { console.warn('Spotify playback_error', message, 'pos', state.positionMs); if (viaSdk) sdkFallback(`${message} en el segundo ${Math.round(state.positionMs / 1000)}`); });
    sdk.addListener('player_state_changed', onSdkState);
    sdk.connect().then((ok) => { if (!ok) fail('Spotify no aceptó conectar el reproductor interno'); });
    // Si en 15 s no quedó listo, decimos por qué en vez de quedarnos esperando
    setTimeout(() => { if (sdkState === 'loading') fail('El reproductor de Spotify no terminó de arrancar (¿Widevine sin descargar? Reinicia la app)'); }, 15000);
  };
  if (window.Spotify?.Player) window.onSpotifyWebPlaybackSDKReady();
  else loadScript('https://sdk.scdn.co/spotify-player.js').catch(() => fail('No se pudo cargar el reproductor de Spotify'));
}

/** Espera a que el reproductor interno esté listo (al abrir la app tarda unos segundos). */
async function waitSdk(ms = 12000) {
  if (sdkState === 'off' || sdkState === 'failed') { sdkState = sdkState === 'failed' ? 'off' : sdkState; initSpotifySdk(); }
  const end = performance.now() + ms;
  while (sdkState === 'loading' && performance.now() < end) await sleep(250);
  return sdkState === 'ready' && !!sdkDevice;
}

async function playSpotify(t) {
  set({ busy: true });
  sdkConfirmed = false;
  const inApp = prefs.get('spInApp', true);
  if (inApp && !sdkRejected) await waitSdk();
  if (inApp && sdkState === 'ready' && sdkDevice && !sdkRejected) {
    try {
      sdk.activateElement?.();
      await spotify.playOn(sdkDevice, t.ref);
      viaSdk = true; errorStreak = 0; spBase = 0; spStamp = performance.now();
      set({ playing: true, busy: false });
      // Si en 8 s no empezó a sonar dentro de la app, pasamos a la app de Spotify
      clearTimeout(sdkWatch);
      // Revisa que de verdad esté sonando aquí (si suena, aunque Spotify cambie el id de la canción, se queda)
      sdkWatch = setTimeout(async () => {
        if (!viaSdk || current()?.ref !== t.ref || sdkConfirmed) return;
        const st = await sdk.getCurrentState().catch(() => null);
        if (st && st.position > 0) { sdkConfirmed = true; return; }
        sdkFallback('no empezó a sonar');
      }, 12000);
      return;
    } catch (e) { console.warn('SDK', e); set({ spotifySdkError: 'Spotify rechazó la orden de reproducir: ' + e.message }); }
  }
  viaSdk = false;
  // Con «Reproducir dentro de Mi Música» activado NUNCA abrimos la app de Spotify: avisamos el motivo
  if (inApp) {
    sdkRejected = false;
    const why = state.spotifySdkError || 'el reproductor interno no está listo';
    toast('Spotify no pudo sonar dentro de Mi Música: ' + why, 9000);
    set({ busy: false, playing: false });
    return;
  }
  try {
    await spotify.play(t.ref);
    errorStreak = 0; spBase = 0; spStamp = performance.now();
    set({ playing: true });
    startSpotifyPoll();
  } catch (e) { toast(e.message); }
  set({ busy: false });
}

/** Spotify rechazó el reproductor interno: seguimos con la app de Spotify sin cortar la música. */
function sdkFallback(why) {
  clearTimeout(sdkWatch);
  const t = current();
  viaSdk = false;
  set({ spotifySdkError: `Spotify no dejó sonar dentro de la app (${why})`, playing: false });
  try { sdk?.pause(); } catch {}
  if (!prefs.get('spInApp', true)) { sdkRejected = true; if (t?.source === 'SPOTIFY') playSpotify(t); }
  else toast(`Spotify no dejó sonar dentro de Mi Música (${why}). Mira Ajustes → Spotify`, 9000);
}

function onSdkState(st) {
  const t = current();
  if (!st || !t || t.source !== 'SPOTIFY' || !viaSdk) return;
  const cur = st.track_window?.current_track;
  const id = t.ref.split(':').pop();
  const ours = cur && (cur.uri === t.ref || cur.linked_from?.uri === t.ref || cur.id === id || cur.linked_from?.id === id || (!sdkConfirmed && !st.paused));
  const nearEnd = state.durationMs > 0 && state.positionMs >= state.durationMs - 4000;
  if (!ours) { if (sdkConfirmed && nearEnd) { sdkConfirmed = false; onTrackEnded(); } return; }
  const endedHere = sdkConfirmed && st.paused && st.position === 0 && (nearEnd || st.track_window?.previous_tracks?.some((p) => p.uri === t.ref));
  if (endedHere) { sdkConfirmed = false; onTrackEnded(); return; }
  sdkConfirmed = true;
  spBase = st.position; spStamp = performance.now();
  state.positionMs = st.position; if (st.duration) state.durationMs = st.duration;
  if (state.playing !== !st.paused) set({ playing: !st.paused });
}

function startSpotifyPoll() {
  clearInterval(spPoll);
  spLastPos = 0; spLastDur = 0;
  const ref = current()?.ref;
  spPoll = setInterval(async () => {
    const t = current();
    if (!t || t.source !== 'SPOTIFY' || t.ref !== ref) { clearInterval(spPoll); return; }
    let st; try { st = await spotify.state(); } catch { return; }
    if (!st) return;
    const nearEnd = spLastDur > 0 && spLastPos >= spLastDur - 3000;
    if (nearEnd && (st.uri !== t.ref || (!st.playing && st.progressMs < spLastPos))) { clearInterval(spPoll); onTrackEnded(); return; }
    if (st.uri === t.ref) {
      spBase = st.progressMs; spStamp = performance.now();
      state.positionMs = st.progressMs; if (st.durationMs) state.durationMs = st.durationMs;
      spLastPos = st.progressMs; spLastDur = st.durationMs;
      if (st.playing !== state.playing) set({ playing: st.playing });
    }
  }, 1000);
}

// ---- YouTube ----
function playYouTube(t) {
  if (ytReady) yt.loadVideoById(t.ref); else ytPending = t.ref;
  ytWatch = setTimeout(() => {
    if (current()?.ref === t.ref && !state.playing && state.positionMs === 0)
      toast(ytReady ? 'YouTube no empezó a reproducir. Toca ▶ o prueba otro resultado' : 'El reproductor de YouTube no cargó. Revisa tu conexión');
  }, 15000);
}
function onYtState(s) {
  if (current()?.source !== 'YOUTUBE') return;
  if (s === 1) { errorStreak = 0; clearTimeout(ytWatch); set({ playing: true }); }
  else if (s === 2) set({ playing: false });
  else if (s === 0) { set({ playing: false }); onTrackEnded(); }
}
function onYtError(code) {
  if (current()?.source !== 'YOUTUBE') return;
  clearTimeout(ytWatch);
  toast({ 101: 'Este video no permite reproducirse fuera de YouTube. Saltando…', 150: 'Este video no permite reproducirse fuera de YouTube. Saltando…', 100: 'El video no existe o es privado. Saltando…' }[code]
    || `YouTube no pudo reproducir este video (error ${code}). Saltando…`);
  skipAfterError();
}

// ---- SoundCloud ----
function playSoundCloud(t) {
  const url = t.ref;
  if (!window.SC) { toast('SoundCloud no cargó todavía'); return; }
  if (!sc) {
    scFrame = document.getElementById('sc-frame');
    scFrame.src = 'https://w.soundcloud.com/player/?url=' + encodeURIComponent(url) + '&auto_play=true&visual=false&hide_related=true';
    sc = SC.Widget(scFrame);
    const E = SC.Widget.Events;
    sc.bind(E.READY, () => { sc.setVolume(state.volume); sc.play(); });
    sc.bind(E.PLAY, () => { if (current()?.source !== 'SOUNDCLOUD') return; errorStreak = 0; sc.getDuration((d) => { if (d) state.durationMs = d; }); set({ playing: true }); });
    sc.bind(E.PAUSE, () => { if (current()?.source === 'SOUNDCLOUD') set({ playing: false }); });
    sc.bind(E.PLAY_PROGRESS, (e) => { if (current()?.source === 'SOUNDCLOUD') state.positionMs = e.currentPosition; });
    sc.bind(E.FINISH, () => { if (current()?.source === 'SOUNDCLOUD') { set({ playing: false }); onTrackEnded(); } });
    sc.bind(E.ERROR, () => { if (current()?.source === 'SOUNDCLOUD') { toast('SoundCloud no pudo reproducir esta canción'); skipAfterError(); } });
  } else {
    sc.load(url, { auto_play: true, callback: () => { sc.setVolume(state.volume); sc.play(); } });
  }
}

// ======================= LETRAS =======================

export async function loadLyrics() {
  const t = current(); if (!t || state.lyricsFor === t.ref) return;
  set({ lyricsFor: t.ref, lyrics: null, lyricsLoading: true });
  for (let i = 0; i < 6 && !(state.durationMs > 0); i++) await new Promise((r) => setTimeout(r, 500));
  const l = await getLyrics(t, state.durationMs).catch(() => null);
  if (current()?.ref === t.ref) set({ lyrics: l, lyricsLoading: false });
}

export function toggleLyrics() {
  const on = !state.showLyrics; prefs.set('showLyrics', on); set({ showLyrics: on });
  if (on) loadLyrics();
}

// ======================= PROVEEDORES (uno por plataforma) =======================
// Todos con la misma interfaz: search · handlesLink · getMetadata · play · pause · resume · seek · stop

const spotifyControl = async (play) => {
  if (viaSdk && sdk) { (play ? sdk.resume() : sdk.pause()).then(() => set({ playing: play })); return; }
  // Con el modo «dentro de Mi Música», reanudar = volver a arrancar la canción aquí en el mismo segundo
  if (prefs.get('spInApp', true)) {
    if (!play) { set({ playing: false }); return; }
    const t = current(); if (!t) return;
    sdkRejected = false;
    if (!(await waitSdk())) { toast('Spotify no pudo sonar dentro de Mi Música: ' + (state.spotifySdkError || 'el reproductor interno no está listo'), 9000); return; }
    try {
      sdk.activateElement?.();
      await spotify.playOn(sdkDevice, t.ref, state.positionMs);
      viaSdk = true; sdkConfirmed = false; spBase = state.positionMs; spStamp = performance.now();
      set({ playing: true });
    } catch (e) { toast(e.message); }
    return;
  }
  (play ? spotify.resume() : spotify.pause())
    .then(() => { spStamp = performance.now(); spBase = state.positionMs; set({ playing: play }); if (play) startSpotifyPoll(); })
    .catch((e) => toast(e.message));
};

export const providers = {
  /** Spotify: Web API para buscar; suena con el reproductor oficial (dentro de la app o la app de Spotify). */
  SPOTIFY: {
    source: 'SPOTIFY',
    get searchUnavailableReason() { return !spotify.isConfigured ? 'Falta el Client ID' : !spotify.isLoggedIn ? 'Falta iniciar sesión' : null; },
    search: (q) => spotify.search(q),
    handlesLink: (host) => host === 'open.spotify.com',
    async getMetadata(url) {
      const id = new URL(url).pathname.match(/track\/([A-Za-z0-9]+)/)?.[1];
      if (!id) throw new ApiError('Solo se pueden abrir canciones de Spotify (no álbumes ni playlists)');
      return spotify.track(id);
    },
    play: (t) => playSpotify(t),
    pause: () => spotifyControl(false),
    resume: () => spotifyControl(true),
    seek(ms) { spBase = ms; spStamp = performance.now(); if (viaSdk && sdk) sdk.seek(ms); else if (!prefs.get('spInApp', true)) spotify.seek(ms).catch(() => {}); },
    stop() { clearInterval(spPoll); if (viaSdk && sdk) sdk.pause(); else if (!prefs.get('spInApp', true)) spotify.pause().catch(() => {}); },
  },
  /** YouTube: Data API para buscar; suena con el reproductor oficial IFrame. */
  YOUTUBE: {
    source: 'YOUTUBE',
    get searchUnavailableReason() { return youtube.isConfigured ? null : 'Falta la clave de YouTube'; },
    search: (q) => youtube.search(q),
    handlesLink: (host) => host === 'youtu.be' || host.endsWith('youtube.com'),
    async getMetadata(url) {
      const u = new URL(url);
      const id = u.host.endsWith('youtu.be') ? u.pathname.slice(1) : (u.searchParams.get('v') || u.pathname.match(/\/(shorts|embed|live)\/([\w-]{6,})/)?.[2]);
      if (!id) throw new ApiError('No encontré el video en ese enlace');
      return youtube.fromId(id);
    },
    play: (t) => playYouTube(t),
    pause() { if (ytReady) yt.pauseVideo(); },
    resume() { if (ytReady) yt.playVideo(); },
    seek(ms) { if (ytReady) yt.seekTo(ms / 1000, true); },
    stop() { clearTimeout(ytWatch); if (ytReady) yt.pauseVideo(); },
  },
  /** SoundCloud: Widget API oficial por URL pública, sin claves (se busca dentro de SoundCloud). */
  SOUNDCLOUD: {
    source: 'SOUNDCLOUD',
    get searchUnavailableReason() { return soundcloud.isConfigured ? null : 'Se busca dentro de SoundCloud'; },
    search: (q) => soundcloud.search(q),
    handlesLink: (host) => host.endsWith('soundcloud.com'),
    getMetadata: (url) => soundcloud.fromUrl(url),
    play: (t) => playSoundCloud(t),
    pause() { if (sc) sc.pause(); },
    resume() { if (sc) sc.play(); },
    seek(ms) { if (sc) sc.seekTo(ms); },
    stop() { if (sc) sc.pause(); },
  },
};
