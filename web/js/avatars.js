// Avatares animados: bailan en la tarjeta de la letra cuando la canción no tiene letra sincronizada
// (o si activas el "modo avatar"). Igual que en el teléfono: 4 avatares, automático por género,
// tu propio GIF con el fondo quitado y ondas que escuchan la música de verdad.
import { state, set, prefs, current, primaryArtist, toast } from './store.js';
import { artistInfo } from './controller.js';

const desk = window.mimusica || null;

// ======================= Catálogo =======================

export const AUTO = 'auto';
export const AVATARS = [
  { id: 'chibi', name: 'Chibi Anime', style: 'Pop · Electrónica', accent: '#FF7EB6', bpm: 128 },
  { id: 'lofi', name: 'Chica Lo-Fi', style: 'Chill · R&B · Indie', accent: '#B39DFF', bpm: 80 },
  { id: 'neon_bot', name: 'Bot Neón', style: 'Trap · Hip-Hop · Urbano', accent: '#3DF5FF', bpm: 140 },
  { id: 'pixel_cat', name: 'Gato DJ Pixel', style: 'Retro · Instrumental', accent: '#FFC94D', bpm: 120 },
];
export const CUSTOM = { id: 'custom', name: 'Tu GIF', style: 'Tu propio avatar', accent: '#8B7CFF', bpm: 120 };
const byIdRaw = (id) => AVATARS.find((a) => a.id === id) || (id === 'custom' && custom ? CUSTOM : null);

/** Elige el avatar según el género: Hip-Hop/Trap/Urbano → Bot Neón · Lo-Fi/R&B/Indie → Lo-Fi · Pop/EDM → Chibi · lo demás → Gato DJ */
export function getAvatarByGenre(genre) {
  const g = (genre || '').toLowerCase();
  const has = (...k) => k.some((x) => g.includes(x));
  if (has('hip hop', 'hip-hop', 'rap', 'trap', 'urban', 'urbano', 'drill', 'reggaeton', 'reggaetón', 'dembow', 'corrido', 'grime', 'phonk')) return AVATARS[2];
  if (has('lo-fi', 'lofi', 'chill', 'r&b', 'rnb', 'indie', 'soul', 'bedroom', 'acoustic', 'acústic', 'jazz', 'alternativ')) return AVATARS[1];
  if (has('pop', 'edm', 'electro', 'dance', 'house', 'techno', 'trance', 'k-pop', 'j-pop', 'anime', 'vocaloid', 'dubstep', 'disco')) return AVATARS[0];
  return AVATARS[3];
}
/** Si el servicio no da el género, una pista por el título. */
export function guessGenreFromText(text) {
  const x = (text || '').toLowerCase();
  if (['lofi', 'lo-fi', 'chill', 'study', 'relax'].some((k) => x.includes(k))) return 'lofi';
  if (['freestyle', 'rap', 'trap', 'drill', 'bzrp', 'session', 'corrido'].some((k) => x.includes(k))) return 'rap';
  if (['remix', 'edm', 'house', 'techno', 'mix', 'dance'].some((k) => x.includes(k))) return 'edm';
  if (['instrumental', '8 bit', '8-bit', 'ost', 'soundtrack', 'piano'].some((k) => x.includes(k))) return 'instrumental';
  return null;
}

// ---- elección guardada + género de la canción ----
export const avatarPrefs = {
  get choice() { return prefs.get('avatarChoice', AUTO); },
  set choice(v) { prefs.set('avatarChoice', v); set({ avatarTick: (state.avatarTick || 0) + 1 }); },
  get always() { return prefs.get('avatarAlways', false); },
  set always(v) { prefs.set('avatarAlways', v); set({ avatarTick: (state.avatarTick || 0) + 1 }); },
};
let genre = null, genreFor = null;
const genreCache = new Map();
export function resolveGenre() {
  const t = current(); if (!t) { genre = null; return; }
  if (genreFor === t.ref) return;
  genreFor = t.ref;
  const artist = primaryArtist(t).toLowerCase();
  genre = genreCache.get(artist) ?? guessGenreFromText(`${t.title} ${t.artist}`);
  if (!artist || genreCache.has(artist)) return;
  artistInfo(primaryArtist(t)).then((info) => {
    const g = info?.genres?.join(', ') || null;
    genreCache.set(artist, g);
    if (g && current()?.ref === t.ref) { genre = g; set({ avatarTick: (state.avatarTick || 0) + 1 }); }
  }).catch(() => {});
}
export const autoAvatar = () => getAvatarByGenre(genre);
export const activeAvatar = () => (avatarPrefs.choice === AUTO ? autoAvatar() : byIdRaw(avatarPrefs.choice) || autoAvatar());
export const avatarLabel = () => (avatarPrefs.choice === AUTO ? 'Auto' : activeAvatar().name);
/** ¿La tarjeta de la letra muestra el avatar? (sin letra sincronizada, o modo avatar) */
export const avatarShown = () => !state.lyricsLoading && (avatarPrefs.always || !state.lyrics?.synced?.length);

// ======================= Escuchar la música (audio de la PC) =======================
// En la app de PC se lee el sonido que sale de la computadora (no el micrófono) y se analiza con Web Audio.

export const listen = { active: false, bands: new Float32Array(26), level: 0, kick: 0 };
let analyser = null, freq = null, stream = null, peak = 1, bassAvg = 0, kickT = 0;
const target = new Float32Array(26);
let targetLevel = 0;

export async function startListening(fromClick = false) {
  if (listen.active) return true;
  try {
    stream = await navigator.mediaDevices.getDisplayMedia({ audio: true, video: true });
    stream.getVideoTracks().forEach((t) => t.stop()); // solo nos interesa el audio
    if (!stream.getAudioTracks().length) throw new Error('sin audio');
    const ctx = new AudioContext();
    const src = ctx.createMediaStreamSource(stream);
    analyser = ctx.createAnalyser(); analyser.fftSize = 2048; analyser.smoothingTimeConstant = 0.35;
    src.connect(analyser); // no se conecta a la salida: así no se escucha doble
    freq = new Uint8Array(analyser.frequencyBinCount);
    listen.active = true; prefs.set('avatarListen', true);
    set({ avatarTick: (state.avatarTick || 0) + 1 });
    return true;
  } catch (e) {
    console.warn('No se pudo escuchar el audio', e);
    if (fromClick) toast(desk ? 'Tu PC no dejó leer el audio; el avatar baila al ritmo normal' : 'Esto solo funciona en la app de PC');
    return false;
  }
}
export function stopListening() {
  stream?.getTracks().forEach((t) => t.stop()); stream = null; analyser = null; listen.active = false;
}

function analyse(dt) {
  if (!analyser) return;
  analyser.getByteFrequencyData(freq);
  const sr = analyser.context.sampleRate; const hzPerBin = sr / analyser.fftSize; const n = freq.length;
  const fLo = 60, fHi = Math.min(12000, sr / 2), B = 26;
  let frameMax = 0;
  for (let b = 0; b < B; b++) {
    const f0 = fLo * (fHi / fLo) ** (b / B), f1 = fLo * (fHi / fLo) ** ((b + 1) / B);
    const k0 = Math.max(1, Math.floor(f0 / hzPerBin)), k1 = Math.min(n - 1, Math.max(k0 + 1, Math.floor(f1 / hzPerBin)));
    let sum = 0; for (let k = k0; k < k1; k++) sum += freq[k];
    target[b] = sum / (k1 - k0); frameMax = Math.max(frameMax, target[b]);
  }
  peak = Math.max(peak * 0.995, frameMax, 40);
  for (let b = 0; b < B; b++) target[b] = Math.min(1, target[b] / peak) ** 1.6;
  const bass = (target[0] + target[1] + target[2] + target[3]) / 4;
  bassAvg = bassAvg * 0.92 + bass * 0.08;
  if (bass > bassAvg * 1.35 && bass > 0.25) kickT = 1;
  targetLevel = Math.min(1, bass * 0.65 + target.reduce((a, x) => a + x, 0) / B * 0.35);
  // Suave en cada cuadro: sube rápido, baja despacio
  const up = 1 - Math.exp(-dt * 30), down = 1 - Math.exp(-dt * 7);
  for (let b = 0; b < B; b++) listen.bands[b] += (target[b] - listen.bands[b]) * (target[b] > listen.bands[b] ? up : down);
  listen.level += (targetLevel - listen.level) * (targetLevel > listen.level ? up : down);
  listen.kick = Math.max(kickT, listen.kick * Math.exp(-dt * 6)); kickT *= Math.exp(-dt * 10);
}

// ======================= Tu propio GIF o video (fondo quitado) =======================

let custom = null; // GIF: { kind:'gif', frames: ImageBitmap[], delays, method } · video: { kind:'video', video, bg, method, removeBg }
/** Cuánto fondo quitar (más alto = quita también sombras y bordes parecidos al fondo). */
export const cutTol = { get value() { return prefs.get('avatarTol', 46); }, set value(v) { prefs.set('avatarTol', v); } };
export const customAvatar = () => custom;
const DB = 'mm-avatar';
const idb = () => new Promise((res, rej) => { const r = indexedDB.open(DB, 1); r.onupgradeneeded = () => r.result.createObjectStore('gif'); r.onsuccess = () => res(r.result); r.onerror = () => rej(r.error); });
async function idbPut(k, v) { const db = await idb(); return new Promise((res, rej) => { const tx = db.transaction('gif', 'readwrite'); tx.objectStore('gif').put(v, k); tx.oncomplete = res; tx.onerror = () => rej(tx.error); }); }
async function idbGet(k) { const db = await idb(); return new Promise((res, rej) => { const r = db.transaction('gif').objectStore('gif').get(k); r.onsuccess = () => res(r.result); r.onerror = () => rej(r.error); }); }

export async function loadCustom() {
  try {
    const vm = await idbGet('videoMeta');
    if (vm?.active) { const blob = await idbGet('video'); if (blob) { custom = await setupVideo(blob, vm.removeBg); set({ avatarTick: (state.avatarTick || 0) + 1 }); return; } }
    const m = await idbGet('frames'); if (!m?.blobs?.length) return;
    custom = { kind: 'gif', frames: await Promise.all(m.blobs.map((b) => createImageBitmap(b))), delays: m.delays, method: m.method };
    set({ avatarTick: (state.avatarTick || 0) + 1 });
  } catch (e) { console.warn(e); }
}

// ---- Video: se reproduce completo (sin sonido) y se le quita el fondo en vivo, cuadro por cuadro ----
async function setupVideo(blob, removeBg) {
  const video = document.createElement('video');
  video.muted = true; video.loop = true; video.playsInline = true; video.preload = 'auto';
  video.src = URL.createObjectURL(blob);
  await new Promise((res, rej) => { video.onloadeddata = res; video.onerror = () => rej(new Error('No pude abrir ese video')); });
  // Color del fondo: del primer cuadro
  const snap = document.createElement('canvas'); const s = Math.min(1, 320 / Math.max(video.videoWidth, video.videoHeight));
  snap.width = Math.max(1, Math.round(video.videoWidth * s)); snap.height = Math.max(1, Math.round(video.videoHeight * s));
  snap.getContext('2d').drawImage(video, 0, 0, snap.width, snap.height);
  const bg = removeBg ? flatBackground(snap) : null;
  return { kind: 'video', video, bg, removeBg, method: !removeBg ? 'original' : bg ? 'liso' : 'complicado', work: snap, out: null, at: -1 };
}

/** Elegir un video como avatar. */
export async function importVideo(file, removeBg = true) {
  if (file) await idbPut('video', file);
  const blob = file || await idbGet('video');
  if (!blob) throw new Error('Primero elige un video');
  if (custom?.kind === 'video') { custom.video.pause(); URL.revokeObjectURL(custom.video.src); }
  custom = await setupVideo(blob, removeBg);
  await idbPut('videoMeta', { active: true, removeBg });
  avatarPrefs.choice = 'custom';
  toast(custom.method === 'liso' ? 'Listo: le quito el fondo a tu video ✔' : custom.method === 'complicado'
    ? 'Ese fondo es complicado: en la PC solo se quita el fondo liso. Se usa con su fondo' : 'Listo: tu video con su fondo original');
}

/** Cuadro actual del video, ya sin fondo (se calcula una vez por cuadro de pantalla). */
function videoFrame(now) {
  const c = custom; const v = c.video;
  if (c.at === now && c.out) return c.out;
  c.at = now;
  const w = c.work.width, h = c.work.height; const ctx = c.work.getContext('2d', { willReadFrequently: true });
  ctx.clearRect(0, 0, w, h); ctx.drawImage(v, 0, 0, w, h);
  if (c.removeBg && c.bg) removeFlat(c.work, cutTol.value, c.bg, true);
  c.out = c.work; return c.out;
}

/** Lee el GIF, le quita el fondo liso cuadro por cuadro y lo guarda. */
export async function importGif(file, removeBg = true) {
  if (file) await idbPut('original', file);
  const blob = file || await idbGet('original');
  if (!blob) throw new Error('Primero elige un GIF');
  set({ avatarImport: 0 });
  try {
    const { frames, delays } = await decodeGif(blob);
    if (!frames.length) throw new Error('No pude leer ese GIF');
    let method = 'original';
    let out = frames;
    if (removeBg) {
      if (flatBackground(frames[0])) {
        method = 'liso';
        out = [];
        for (let i = 0; i < frames.length; i++) { out.push(removeFlat(frames[i], cutTol.value) || frames[i]); set({ avatarImport: (i + 1) / frames.length }); if (i % 6 === 5) await new Promise((r) => setTimeout(r)); }
      } else method = 'complicado';
    }
    const blobs = await Promise.all(out.map((c) => new Promise((r) => c.toBlob(r, 'image/png'))));
    await idbPut('frames', { blobs, delays, method });
    await idbPut('videoMeta', { active: false });
    if (custom?.kind === 'video') { custom.video.pause(); URL.revokeObjectURL(custom.video.src); }
    custom = { kind: 'gif', frames: await Promise.all(blobs.map((b) => createImageBitmap(b))), delays, method };
    avatarPrefs.choice = 'custom';
    toast(method === 'liso' ? 'Listo: le quité el fondo a tu GIF ✔' : method === 'complicado'
      ? 'Ese fondo es complicado: en la PC solo se quita el fondo liso. Se usa con su fondo' : 'Listo: tu GIF con su fondo original');
  } finally { set({ avatarImport: null }); }
}

async function decodeGif(blob) {
  const MAX = 90, SIDE = 360;
  const toCanvas = (src, w, h) => { const s = Math.min(1, SIDE / Math.max(w, h)); const c = document.createElement('canvas'); c.width = Math.max(1, Math.round(w * s)); c.height = Math.max(1, Math.round(h * s)); c.getContext('2d').drawImage(src, 0, 0, c.width, c.height); return c; };
  if ('ImageDecoder' in window) {
    const dec = new ImageDecoder({ data: await blob.arrayBuffer(), type: blob.type || 'image/gif' });
    await dec.tracks.ready;
    const count = dec.tracks.selectedTrack?.frameCount || 1;
    const step = Math.max(1, Math.ceil(count / MAX));
    const frames = [], delays = [];
    for (let i = 0; i < count && frames.length < MAX; i += step) {
      const { image } = await dec.decode({ frameIndex: i });
      frames.push(toCanvas(image, image.displayWidth, image.displayHeight));
      delays.push(Math.max(20, ((image.duration || 60000) / 1000) * step));
      image.close();
    }
    return { frames, delays };
  }
  const img = await createImageBitmap(blob);
  return { frames: [toCanvas(img, img.width, img.height)], delays: [1000] };
}

/** Color del fondo si la mayoría de la orilla es de un solo color; null si el fondo es complicado. */
function flatBackground(c) {
  const w = c.width, h = c.height; const px = c.getContext('2d').getImageData(0, 0, w, h).data;
  const counts = new Map(); let total = 0;
  const add = (i) => { if (px[i + 3] < 40) return; const q = (px[i] >> 4) << 8 | (px[i + 1] >> 4) << 4 | (px[i + 2] >> 4); counts.set(q, (counts.get(q) || 0) + 1); total++; };
  for (let x = 0; x < w; x++) { add(x * 4); add(((h - 1) * w + x) * 4); }
  for (let y = 0; y < h; y++) { add(y * w * 4); add((y * w + w - 1) * 4); }
  if (total < (2 * (w + h)) / 3) return null;
  let best = null, bn = 0; for (const [k, v] of counts) if (v > bn) { bn = v; best = k; }
  if (bn < total * 0.6) return null;
  let r = 0, g = 0, b = 0, n = 0;
  const acc = (i) => { const q = (px[i] >> 4) << 8 | (px[i + 1] >> 4) << 4 | (px[i + 2] >> 4); if (q === best) { r += px[i]; g += px[i + 1]; b += px[i + 2]; n++; } };
  for (let x = 0; x < w; x++) { acc(x * 4); acc(((h - 1) * w + x) * 4); }
  for (let y = 0; y < h; y++) { acc(y * w * 4); acc((y * w + w - 1) * 4); }
  return n ? [r / n, g / n, b / n] : null;
}
function removeFlat(c, tol = 46, bgGiven = null, inPlace = false) {
  const bg = bgGiven || flatBackground(c); if (!bg) return null;
  const w = c.width, h = c.height; const ctx = c.getContext('2d', { willReadFrequently: true }); const img = ctx.getImageData(0, 0, w, h); const px = img.data;
  const near = (i) => { if (px[i * 4 + 3] < 40) return true; const dr = px[i * 4] - bg[0], dg = px[i * 4 + 1] - bg[1], db = px[i * 4 + 2] - bg[2]; return dr * dr + dg * dg + db * db < tol * tol; };
  const removed = new Uint8Array(w * h); const q = new Int32Array(w * h); let head = 0, tail = 0;
  const seed = (i) => { if (!removed[i] && near(i)) { removed[i] = 1; q[tail++] = i; } };
  for (let x = 0; x < w; x++) { seed(x); seed((h - 1) * w + x); }
  for (let y = 0; y < h; y++) { seed(y * w); seed(y * w + w - 1); }
  while (head < tail) { const i = q[head++]; const x = i % w, y = (i / w) | 0; if (x > 0) seed(i - 1); if (x < w - 1) seed(i + 1); if (y > 0) seed(i - w); if (y < h - 1) seed(i + w); }
  for (let i = 0; i < w * h; i++) {
    if (removed[i]) { px[i * 4 + 3] = 0; continue; }
    const x = i % w, y = (i / w) | 0;
    const edge = (x > 0 && removed[i - 1]) || (x < w - 1 && removed[i + 1]) || (y > 0 && removed[i - w]) || (y < h - 1 && removed[i + w]);
    if (edge && near(i)) px[i * 4 + 3] = 110; // borde suave
  }
  if (inPlace) { ctx.putImageData(img, 0, 0); return c; }
  const out = document.createElement('canvas'); out.width = w; out.height = h; out.getContext('2d').putImageData(img, 0, 0);
  return out;
}

// ======================= Dibujo (un solo ciclo para todas las tarjetas) =======================

let amp = 0, last = 0, frameIdx = 0, frameAt = 0;
const TWO_PI = Math.PI * 2;

function loop(now) {
  const dt = last ? Math.min(0.05, (now - last) / 1000) : 1 / 60; last = now;
  amp += ((state.playing ? 1 : 0) - amp) * (1 - Math.exp(-dt * 6));
  if (listen.active) analyse(dt);
  const canvases = document.querySelectorAll('canvas[data-avatar]');
  if (canvases.length) {
    if (custom?.kind === 'video') {
      const v = custom.video;
      if (state.playing && v.paused) v.play().catch(() => {}); else if (!state.playing && !v.paused) v.pause();
      v.playbackRate = listen.active ? Math.max(0.5, Math.min(2, 0.7 + listen.level * 0.8)) : 1;
    } else if (custom && custom.frames.length > 1 && state.playing) {
      const speed = listen.active ? 0.7 + listen.level * 0.8 : 1;
      if (now - frameAt > custom.delays[frameIdx % custom.delays.length] / speed) { frameIdx = (frameIdx + 1) % custom.frames.length; frameAt = now; }
    }
    canvases.forEach((c) => drawCanvas(c, now));
  }
  requestAnimationFrame(loop);
}
requestAnimationFrame(loop);

function drawCanvas(c, now) {
  const dpr = window.devicePixelRatio || 1;
  const w = c.clientWidth, h = c.clientHeight; if (!w || !h) return;
  if (c.width !== Math.round(w * dpr) || c.height !== Math.round(h * dpr)) { c.width = Math.round(w * dpr); c.height = Math.round(h * dpr); }
  const ctx = c.getContext('2d'); ctx.setTransform(dpr, 0, 0, dpr, 0, 0); ctx.clearRect(0, 0, w, h);
  const av = c.dataset.avatar === 'custom' ? CUSTOM : (AVATARS.find((a) => a.id === c.dataset.avatar) || AVATARS[3]);
  const preview = c.dataset.preview === '1';
  const a = preview ? 1 : (listen.active ? amp * Math.min(1.6, 0.25 + 1.05 * listen.level + 0.35 * listen.kick) : amp);
  const d = { p: ((now / (120000 / av.bpm)) % 1) * TWO_PI, s: ((now / 3600) % 1) * TWO_PI, a, raw: amp };
  if (c.dataset.kind === 'viz') return drawViz(ctx, w, h, d, av.accent);
  if (av.id === 'custom') {
    if (!custom) return;
    if (custom.kind === 'video') {
      if (custom.video.readyState < 2) return;
      const f = videoFrame(now);
      const s = Math.min(w / f.width, h / f.height); ctx.drawImage(f, (w - f.width * s) / 2, (h - f.height * s) / 2, f.width * s, f.height * s);
      return;
    }
    const f = custom.frames[(preview ? Math.floor(now / 80) : frameIdx) % custom.frames.length];
    const s = Math.min(w / f.width, h / f.height); ctx.drawImage(f, (w - f.width * s) / 2, (h - f.height * s) / 2, f.width * s, f.height * s);
    return;
  }
  const g = new G(ctx, w, h);
  if (av.id === 'chibi') chibi(g, d, av.accent); else if (av.id === 'lofi') lofi(g, d, av.accent);
  else if (av.id === 'neon_bot') neonBot(g, d, av.accent); else pixelCat(g, d, av.accent);
}

function drawViz(ctx, w, h, d, color) {
  const bars = 26; const gap = w / bars; const bw = gap * 0.55;
  for (let i = 0; i < bars; i++) {
    const beat = listen.active ? listen.bands[i] : Math.abs(Math.sin(d.p + i * 0.55)) * (0.55 + 0.45 * Math.abs(Math.sin(d.s * 2 + i * 1.7)));
    const bh = h * (0.12 + 0.88 * beat * (listen.active ? 1 : d.raw) + 0.06 * (1 - d.raw) * Math.abs(Math.sin(d.s + i)));
    const grad = ctx.createLinearGradient(0, h - bh, 0, h); grad.addColorStop(0, color + 'D9'); grad.addColorStop(1, color + '40');
    ctx.fillStyle = grad; ctx.beginPath(); ctx.roundRect(i * gap + (gap - bw) / 2, h - bh, bw, bh, bw / 2); ctx.fill();
  }
}

/** Ayudante de dibujo con la misma "unidad" que en el teléfono (el personaje mide ~200u). */
class G {
  constructor(ctx, w, h) { this.c = ctx; this.w = w; this.h = h; this.u = Math.min(w, h) / 200; }
  line(x1, y1, x2, y2, width, color) { const c = this.c; c.strokeStyle = color; c.lineWidth = width; c.lineCap = 'round'; c.beginPath(); c.moveTo(x1, y1); c.lineTo(x2, y2); c.stroke(); }
  circle(x, y, r, color) { const c = this.c; c.fillStyle = color; c.beginPath(); c.arc(x, y, Math.max(0, r), 0, TWO_PI); c.fill(); }
  oval(x, y, w, h, color) { const c = this.c; c.fillStyle = color; c.beginPath(); c.ellipse(x + w / 2, y + h / 2, Math.max(0, w / 2), Math.max(0, h / 2), 0, 0, TWO_PI); c.fill(); }
  rrect(x, y, w, h, r, fill, stroke = 0) { const c = this.c; c.beginPath(); c.roundRect(x, y, w, Math.max(0, h), r); if (stroke) { c.strokeStyle = fill; c.lineWidth = stroke; c.stroke(); } else { c.fillStyle = fill; c.fill(); } }
  /** Como drawArc del teléfono: ángulos en grados, rectángulo (x,y,w,h); fill con centro o solo trazo */
  arc(x, y, w, h, start, sweep, color, { center = false, stroke = 0 } = {}) {
    const c = this.c; c.beginPath();
    if (center) c.moveTo(x + w / 2, y + h / 2);
    c.ellipse(x + w / 2, y + h / 2, w / 2, h / 2, 0, start * Math.PI / 180, (start + sweep) * Math.PI / 180);
    if (stroke) { c.strokeStyle = color; c.lineWidth = stroke; c.lineCap = 'round'; c.stroke(); } else { if (center) c.closePath(); c.fillStyle = color; c.fill(); }
  }
  rotate(deg, px, py, fn) { const c = this.c; c.save(); c.translate(px, py); c.rotate(deg * Math.PI / 180); c.translate(-px, -py); fn(); c.restore(); }
}
const SKIN = '#FFE3CC', INK = '#14102B';
const alpha = (hex, a) => hex + Math.round(Math.max(0, Math.min(1, a)) * 255).toString(16).padStart(2, '0');
const { sin, cos, abs, floor, max } = Math;

// ---------- Chibi Anime (pop) ----------
function chibi(g, d, accent) {
  const { u } = g; const { p, a, s } = d; const hair = '#FF9ACB', hairDark = '#E56FA8';
  const cx = g.w / 2, ground = g.h / 2 + 88 * u;
  const bounce = abs(sin(p)) * 14 * u * a + sin(s) * 1.5 * u * (1 - a);
  const bodyTop = ground - 58 * u - bounce;
  const hx = cx + sin(p) * 4 * u * a, hy = bodyTop - 34 * u;
  g.oval(cx - 30 * u, ground - 3 * u, 60 * u, 9 * u, 'rgba(0,0,0,.25)');
  const kick = sin(p) * 6 * u * a;
  g.line(cx - 9 * u, bodyTop + 40 * u, cx - 11 * u - kick, ground - 4 * u, 8 * u, SKIN);
  g.line(cx + 9 * u, bodyTop + 40 * u, cx + 11 * u - kick, ground - 4 * u, 8 * u, SKIN);
  g.circle(cx - 11 * u - kick, ground - 3 * u, 6 * u, accent); g.circle(cx + 11 * u - kick, ground - 3 * u, 6 * u, accent);
  const c = g.c; const grad = c.createLinearGradient(0, bodyTop, 0, bodyTop + 44 * u); grad.addColorStop(0, accent); grad.addColorStop(1, alpha(accent, 0.7));
  c.fillStyle = grad; c.beginPath(); c.moveTo(cx - 14 * u, bodyTop); c.lineTo(cx + 14 * u, bodyTop); c.lineTo(cx + 28 * u, bodyTop + 44 * u); c.lineTo(cx - 28 * u, bodyTop + 44 * u); c.closePath(); c.fill();
  const up = sin(p) * a;
  const lh = [cx - 30 * u - up * 4 * u, bodyTop - 14 * u - (1 + up) * 12 * u * a + (1 - a) * 30 * u];
  const rh = [cx + 30 * u - up * 4 * u, bodyTop - 14 * u - (1 - up) * 12 * u * a + (1 - a) * 30 * u];
  g.line(cx - 12 * u, bodyTop + 6 * u, lh[0], lh[1], 7 * u, SKIN); g.line(cx + 12 * u, bodyTop + 6 * u, rh[0], rh[1], 7 * u, SKIN);
  g.rotate(sin(p) * 9 * a, cx, bodyTop, () => {
    g.circle(hx, hy + 4 * u, 46 * u, hairDark);
    g.circle(hx - 34 * u, hy - 34 * u, 15 * u, hair); g.circle(hx + 34 * u, hy - 34 * u, 15 * u, hair);
    g.circle(hx, hy + 6 * u, 38 * u, SKIN);
    g.arc(hx - 44 * u, hy - 40 * u, 88 * u, 70 * u, 180, 180, hair, { center: true });
    g.arc(hx - 14 * u, hy - 12 * u, 28 * u, 16 * u, 20, 140, SKIN, { center: true });
    const blink = sin(s * 3) > 0.97 ? 0.15 : 1;
    for (const dx of [-15, 15]) {
      const ex = hx + dx * u, ey = hy + 12 * u;
      g.oval(ex - 7 * u, ey - 9 * u * blink, 14 * u, 18 * u * blink, INK);
      if (blink > 0.5) { g.circle(ex + 2.5 * u, ey - 4 * u, 3.2 * u, '#fff'); g.circle(ex - 2 * u, ey + 4 * u, 2 * u, alpha(accent, 0.8)); }
    }
    g.oval(hx - 30 * u, hy + 22 * u, 12 * u, 6 * u, '#FF6B9A66'); g.oval(hx + 18 * u, hy + 22 * u, 12 * u, 6 * u, '#FF6B9A66');
    g.arc(hx - 6 * u, hy + 24 * u, 12 * u, 8 * u, 20, 140, INK, { stroke: 2.5 * u });
  });
  if (a > 0.05) for (let k = 0; k < 4; k++) {
    const tw = (sin(p * 2 + k * 1.6) + 1) / 2 * Math.min(1, a);
    star(g, cx + [-62, 60, -50, 66][k] * u, hy + [-30, -20, 30, 36][k] * u, (5 + 4 * tw) * u, `rgba(255,255,255,${0.35 + 0.65 * tw})`);
  }
}
function star(g, x, y, r, color) {
  const c = g.c; c.fillStyle = color; c.beginPath(); c.moveTo(x, y - r);
  c.quadraticCurveTo(x, y, x + r, y); c.quadraticCurveTo(x, y, x, y + r); c.quadraticCurveTo(x, y, x - r, y); c.quadraticCurveTo(x, y, x, y - r); c.fill();
}

// ---------- Chica Lo-Fi (chill) ----------
function lofi(g, d, accent) {
  const { u } = g; const { p, a, s } = d; const beanie = '#FF9F7A', hairC = '#5B3A2E';
  const cx = g.w / 2, baseY = g.h / 2 + 90 * u;
  const nod = sin(p) * 7 * a + sin(s) * 1.5; const sway = sin(p / 2) * 3 * u * a;
  const c = g.c; const grad = c.createLinearGradient(0, baseY - 70 * u, 0, baseY + 4 * u); grad.addColorStop(0, accent); grad.addColorStop(1, alpha(accent, 0.75));
  g.rrect(cx - 46 * u + sway, baseY - 70 * u, 92 * u, 74 * u, 30 * u, grad);
  g.line(cx - 8 * u + sway, baseY - 60 * u, cx - 8 * u + sway, baseY - 42 * u, 2.5 * u, 'rgba(255,255,255,.7)');
  g.line(cx + 8 * u + sway, baseY - 60 * u, cx + 8 * u + sway, baseY - 42 * u, 2.5 * u, 'rgba(255,255,255,.7)');
  const mx = cx + 18 * u + sway, my = baseY - 40 * u;
  g.rrect(mx, my, 22 * u, 24 * u, 5 * u, '#F4EFE6');
  g.arc(mx + 16 * u, my + 5 * u, 12 * u, 12 * u, -90, 180, '#F4EFE6', { stroke: 3.5 * u });
  g.circle(mx - 2 * u, my + 14 * u, 7 * u, SKIN); g.circle(mx + 22 * u, my + 18 * u, 7 * u, SKIN);
  for (let k = 0; k < 3; k++) {
    const t = ((s / TWO_PI) + k / 3) % 1;
    g.circle(mx + 6 * u + k * 5 * u + sin(t * 9 + k) * 3 * u, my - 4 * u - t * 30 * u, (2 + t * 3) * u, `rgba(255,255,255,${(1 - t) * 0.35})`);
  }
  const hx = cx + sway, hy = baseY - 104 * u;
  g.rotate(nod, cx + sway, baseY - 72 * u, () => {
    g.rrect(hx - 36 * u, hy - 12 * u, 72 * u, 60 * u, 22 * u, hairC);
    g.circle(hx, hy, 31 * u, SKIN);
    g.arc(hx - 34 * u, hy - 38 * u, 68 * u, 62 * u, 180, 180, beanie, { center: true });
    g.rrect(hx - 36 * u, hy - 12 * u, 72 * u, 10 * u, 5 * u, alpha(beanie, 0.85));
    g.circle(hx, hy - 40 * u, 7 * u, beanie);
    g.arc(hx - 38 * u, hy - 40 * u, 76 * u, 70 * u, 190, 160, INK, { stroke: 5 * u });
    g.rrect(hx - 41 * u, hy - 4 * u, 12 * u, 22 * u, 6 * u, INK); g.rrect(hx + 29 * u, hy - 4 * u, 12 * u, 22 * u, 6 * u, INK);
    g.arc(hx - 17 * u, hy + 2 * u, 11 * u, 7 * u, 0, 180, INK, { stroke: 2.5 * u });
    g.arc(hx + 6 * u, hy + 2 * u, 11 * u, 7 * u, 0, 180, INK, { stroke: 2.5 * u });
    g.oval(hx - 24 * u, hy + 10 * u, 10 * u, 5 * u, '#FF8A8055'); g.oval(hx + 14 * u, hy + 10 * u, 10 * u, 5 * u, '#FF8A8055');
    g.arc(hx - 5 * u, hy + 12 * u, 10 * u, 6 * u, 20, 140, INK, { stroke: 2 * u });
  });
  notes(g, cx - 70 * u, hy, d, 'rgba(255,255,255,');
}

// ---------- Bot Neón (trap/hip-hop) ----------
function neonBot(g, d, accent) {
  const { u } = g; const { p, a, s } = d; const pink = '#FF4FD8';
  const cx = g.w / 2, ground = g.h / 2 + 90 * u;
  const step = floor((p / TWO_PI) * 4) % 4;
  const hit = (1 - ((p / TWO_PI * 4) % 1)) ** 2 * Math.min(1, a);
  const dip = (step % 2 === 0 ? 8 : 3) * u * a + hit * 4 * u;
  const hipY = ground - 46 * u + dip, chestTop = hipY - 58 * u;
  const hx = cx + (step === 1 ? 6 : step === 3 ? -6 : 0) * u * Math.min(1, a), hy = chestTop - 30 * u;
  const glowLine = (x1, y1, x2, y2, col, w) => { g.line(x1, y1, x2, y2, w * 3.2, alpha(col, 0.12)); g.line(x1, y1, x2, y2, w * 1.9, alpha(col, 0.25)); g.line(x1, y1, x2, y2, w, col); };
  const glowRect = (x, y, w, h, col, sw, r) => { g.rrect(x, y, w, h, r, alpha(col, 0.12), sw * 3.2); g.rrect(x, y, w, h, r, alpha(col, 0.25), sw * 1.9); g.rrect(x, y, w, h, r, col, sw); };
  glowLine(cx - 70 * u, ground + 4 * u, cx + 70 * u, ground + 4 * u, alpha(accent, 0.6).slice(0, 7), 2 * u);
  const spread = (step % 2 === 0 ? 20 : 14) * u;
  glowLine(cx - 10 * u, hipY, cx - spread, ground, accent, 5 * u); glowLine(cx + 10 * u, hipY, cx + spread, ground, accent, 5 * u);
  glowRect(cx - 30 * u, chestTop, 60 * u, 60 * u, accent, 4 * u, 14 * u);
  for (let k = 0; k < 3; k++) {
    const h = (8 + 22 * abs(sin(p * 2 + k * 1.3)) * a + 4 * (1 - Math.min(1, a))) * u;
    g.rrect(cx - 16 * u + k * 12 * u, chestTop + 46 * u - h, 7 * u, h, 3 * u, alpha(pink, 0.9));
  }
  const poses = [[-150, -30], [-110, 20], [-200, -70], [160, -20]];
  const [la, ra] = a > 0.05 ? poses[step] : [110, 70];
  const arm = (x, y, deg) => { const r = deg * Math.PI / 180; return [x + cos(r) * 40 * u, y + sin(r) * 40 * u]; };
  const ls = [cx - 30 * u, chestTop + 10 * u], rs = [cx + 30 * u, chestTop + 10 * u];
  const lh = arm(...ls, la), rh = arm(...rs, ra);
  glowLine(...ls, ...lh, accent, 5 * u); glowLine(...rs, ...rh, accent, 5 * u);
  g.circle(...lh, 5 * u, pink); g.circle(...rh, 5 * u, pink);
  glowRect(hx - 30 * u, hy - 24 * u, 60 * u, 48 * u, accent, 4 * u, 16 * u);
  g.rrect(hx - 22 * u, hy - 12 * u, 44 * u, 22 * u, 10 * u, '#0A0A14');
  const eyeH = (4 + 6 * hit) * u;
  g.rrect(hx - 15 * u, hy - 1 * u - eyeH / 2, 10 * u, eyeH, 2 * u, pink); g.rrect(hx + 5 * u, hy - 1 * u - eyeH / 2, 10 * u, eyeH, 2 * u, pink);
  glowLine(hx, hy - 24 * u, hx, hy - 38 * u, accent, 3 * u);
  g.circle(hx, hy - 41 * u, 5 * u, alpha(pink, 0.4 + 0.6 * ((sin(s * 4) + 1) / 2)));
}

// ---------- Gato DJ Pixel (retro) ----------
const CAT = ['..K..........K..', '.KOK........KOK.', '.KOOK......KOOK.', '.KOOOKKKKKKOOOK.', 'KOOOOOOOOOOOOOOK', 'KOGGGGOOOOGGGGOK',
  'KOGGGGGOOGGGGGOK', 'KOOGGOOOOOOGGOOK', 'KOOOOOOPPOOOOOOK', 'KOWWOOKOOKOOWWOK', '.KOWWWWWWWWWWOK.', '..KKKKKKKKKKKK..'];
function pixelCat(g, d, accent) {
  const { u } = g; const { p, a, s } = d; const px = 6 * u;
  const cx = g.w / 2, deckTop = g.h / 2 + 34 * u;
  const bob = (sin(p) > 0 ? 1 : 0) * px * Math.min(1, a);
  const tilt = (sin(p / 2) > 0 ? 1 : -1) * px * 0.5 * Math.min(1, a);
  const left = cx - 8 * px + tilt, top = deckTop - 14 * px + bob;
  const col = { K: INK, O: accent, G: '#0B0B10', W: '#FFF5E6', P: '#FF7A9C' };
  const c = g.c;
  CAT.forEach((line, r) => [...line].forEach((ch, k) => { if (col[ch]) { c.fillStyle = col[ch]; c.fillRect(left + k * px, top + r * px, px + 0.5, px + 0.5); } }));
  c.fillStyle = 'rgba(255,255,255,.7)'; c.fillRect(left + 3 * px, top + 5 * px, px, px); c.fillRect(left + 11 * px, top + 5 * px, px, px);
  g.rrect(cx - 56 * u, deckTop, 112 * u, 40 * u, 8 * u, '#22222C');
  c.fillStyle = alpha(accent, 0.6); c.fillRect(cx - 56 * u, deckTop + 36 * u, 112 * u, 4 * u);
  for (const side of [-1, 1]) {
    const x = cx + side * 30 * u, y = deckTop + 18 * u;
    g.circle(x, y, 15 * u, '#0B0B10'); g.circle(x, y, 4 * u, accent);
    const ang = (p * 2 + side) * (a > 0.05 ? 1 : 0) + s * 0.1;
    g.line(x, y, x + cos(ang) * 13 * u, y + sin(ang) * 13 * u, 1.5 * u, 'rgba(255,255,255,.5)');
  }
  const scr = sin(p * 2) * 6 * u * Math.min(1, a);
  c.fillStyle = accent; c.fillRect(cx - 40 * u + scr, deckTop - 4 * u, 2 * px, 2 * px); c.fillRect(cx + 28 * u - scr, deckTop - 4 * u, 2 * px, 2 * px);
  if (a > 0.05) for (let k = 0; k < 3; k++) {
    const t = ((p / TWO_PI) * 0.5 + k / 3) % 1;
    const x = cx + (k % 2 === 0 ? -1 : 1) * (64 + 8 * k) * u, y = top + 20 * u - t * 70 * u;
    c.fillStyle = `rgba(255,255,255,${(1 - t) * Math.min(1, a)})`; c.fillRect(x, y, px, px); c.fillRect(x + px * 0.8, y - 3 * px, px * 0.5, 3 * px);
  }
}

function notes(g, x0, y0, d, rgbaPrefix) {
  const { u } = g; const { p, s, a } = d; if (a < 0.05) return;
  for (let k = 0; k < 3; k++) {
    const t = ((p / TWO_PI) * 0.35 + k / 3 + s / TWO_PI * 0.3) % 1;
    const nx = x0 + (k % 2 === 0 ? 0 : 140 * u) + sin(t * 6.28 + k) * 6 * u, ny = y0 + 10 * u - t * 80 * u;
    const col = `${rgbaPrefix}${(1 - t) * Math.min(1, a) * 0.8})`;
    g.circle(nx, ny, 4.5 * u, col); g.line(nx + 4 * u, ny, nx + 4 * u, ny - 14 * u, 2.2 * u, col); g.line(nx + 4 * u, ny - 14 * u, nx + 10 * u, ny - 10 * u, 2.2 * u, col);
  }
}

// Al iniciar: cargar tu GIF guardado y, si ya habías activado "escuchar la música", volver a hacerlo
loadCustom();
if (prefs.get('avatarListen', false) && desk) setTimeout(() => startListening(false), 1500);
