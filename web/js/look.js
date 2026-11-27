// Apariencia: color, fondo (portada / tu foto o GIF / degradado), vidrio, nombre y efectos animados
import { prefs, set, state, current } from './store.js';

export const GRADIENTS = [
  ['Noche', ['#14102A', '#0B0A14', '#07070C']], ['Aurora', ['#0B3D3A', '#14254A', '#0A0A16']],
  ['Atardecer', ['#5B1E4F', '#2B1236', '#0C0712']], ['Océano', ['#0A3A5C', '#0A1C33', '#050A14']],
  ['Bosque', ['#16402A', '#0E2418', '#060D09']], ['Fuego', ['#6A1B0A', '#2E0E0A', '#0D0505']],
  ['Neón', ['#3A0CA3', '#1A0B4D', '#07041A']], ['Carbón', ['#2A2A2E', '#151517', '#09090A']],
];
export const SWATCHES = ['#9D8CFF', '#4F7CFF', '#35D0FF', '#00E0B0', '#1DB954', '#FFC542', '#FF8A3D', '#FF3B5C', '#FF6FB5', '#F5F3FF'];
export const EFFECTS = [
  ['NONE', 'Ninguno'], ['RAIN', '🌧 Lluvia'], ['SNOW', '❄️ Nieve'], ['PETALS', '🌸 Pétalos'], ['LEAVES', '🍂 Hojas'],
  ['STARS', '✨ Estrellas'], ['BUBBLES', '🫧 Burbujas'], ['HEARTS', '💗 Corazones'], ['FIREFLIES', '🌟 Luciérnagas'], ['CONFETTI', '🎉 Confeti'],
];

const DEFAULT = {
  accent: '#9D8CFF', bgMode: 'ARTWORK', gradient: 0, blur: 0.85, dim: 0.45, glass: 1, title: 'Mi Música', npArt: true,
  photoUrl: '', hasPhoto: false, fx: 'NONE', fxAmount: 0.35, fxSpeed: 1, fxSize: 1, fxOpacity: 0.8, fxAccent: false,
};
export const look = { ...DEFAULT, ...prefs.get('look', {}) };
let photoObjectUrl = null;

export function saveLook() { prefs.set('look', look); applyLook(); set({}); }
export function resetLook() { Object.assign(look, DEFAULT); idb('delete'); photoObjectUrl = null; saveLook(); }

// ---- foto/GIF de fondo guardado en el navegador interno (IndexedDB) ----
function idb(op, blob) {
  return new Promise((ok) => {
    const req = indexedDB.open('mimusica', 1);
    req.onupgradeneeded = () => req.result.createObjectStore('files');
    req.onerror = () => ok(null);
    req.onsuccess = () => {
      const tx = req.result.transaction('files', op === 'get' ? 'readonly' : 'readwrite');
      const st = tx.objectStore('files');
      const r = op === 'get' ? st.get('bg') : op === 'put' ? st.put(blob, 'bg') : st.delete('bg');
      r.onsuccess = () => ok(r.result ?? null); r.onerror = () => ok(null);
    };
  });
}
export async function setPhotoFile(file) {
  await idb('put', file);
  if (photoObjectUrl) URL.revokeObjectURL(photoObjectUrl);
  photoObjectUrl = URL.createObjectURL(file);
  look.hasPhoto = true; look.photoUrl = ''; look.bgMode = 'PHOTO'; saveLook();
}
export function setPhotoUrl(url) { look.photoUrl = url.trim(); look.hasPhoto = false; look.bgMode = 'PHOTO'; idb('delete'); saveLook(); }
export async function loadPhoto() {
  if (look.hasPhoto) { const b = await idb('get'); if (b) { photoObjectUrl = URL.createObjectURL(b); applyLook(); } }
}
export const photoSrc = () => photoObjectUrl || look.photoUrl || '';

// ---- aplicar: variables CSS + fondo ----
export function applyLook(forceArtwork = false) {
  const r = document.documentElement.style;
  r.setProperty('--accent', look.accent);
  r.setProperty('--glass', look.glass);
  const t = current();
  const npArt = state.npOpen && look.npArt && t?.artwork;
  const mode = npArt ? 'ARTWORK' : look.bgMode;
  const grad = GRADIENTS[mode === 'GRADIENT' ? look.gradient : 0][1];
  const bg = document.getElementById('bg'); if (!bg) return;
  bg.style.background = `radial-gradient(circle at 10% 8%, ${hexA(look.accent, 0.40)}, transparent 55%),
    radial-gradient(circle at 95% 45%, ${hexA(t ? srcColor(t.source) : '#FF5500', 0.25)}, transparent 50%),
    radial-gradient(circle at 20% 95%, rgba(0,194,255,.22), transparent 50%),
    linear-gradient(180deg, ${grad.join(',')})`;
  const img = document.getElementById('bg-img');
  let src = '';
  if (mode === 'ARTWORK') src = t ? (t.artworkHd || t.artwork || '') : '';
  else if (mode === 'PHOTO') src = photoSrc();
  if (img.dataset.src !== src) { img.dataset.src = src; if (src) img.src = src; else img.removeAttribute('src'); }
  img.style.display = src ? 'block' : 'none';
  img.style.opacity = mode === 'ARTWORK' ? '0.55' : '1';
  img.style.filter = `blur(${Math.round(look.blur * 60)}px) saturate(1.15)`;
  const d = look.dim;
  document.getElementById('bg-dim').style.background =
    `linear-gradient(180deg, rgba(11,10,20,${d * 0.7}), rgba(11,10,20,${Math.min(1, d * 1.1)}), rgba(7,7,12,${Math.min(1, d * 1.5)}))`;
  const title = document.getElementById('app-title'); if (title) title.textContent = look.title;
  document.title = look.title;
}
const srcColor = (s) => ({ SPOTIFY: '#1DB954', SOUNDCLOUD: '#FF5500', YOUTUBE: '#FF0033' }[s] || '#9D8CFF');
export function hexA(hex, a) {
  const h = hex.replace('#', ''); const n = parseInt(h.length === 3 ? h.split('').map((c) => c + c).join('') : h, 16);
  return `rgba(${(n >> 16) & 255},${(n >> 8) & 255},${n & 255},${a})`;
}
export function hsvToHex(h, s, v) {
  const f = (n) => { const k = (n + h / 60) % 6; return v - v * s * Math.max(0, Math.min(k, 4 - k, 1)); };
  return '#' + [f(5), f(3), f(1)].map((x) => Math.round(x * 255).toString(16).padStart(2, '0')).join('');
}

// ======================= EFECTOS =======================
let parts = [], partsKey = '';
function rng(seed) { return () => { seed = (seed * 1664525 + 1013904223) >>> 0; return seed / 4294967296; }; }

export function startEffects() {
  const cv = document.getElementById('fx'); const ctx = cv.getContext('2d');
  const t0 = performance.now();
  const frame = (now) => {
    requestAnimationFrame(frame);
    if (document.hidden) return;
    const eff = look.fx;
    const dpr = window.devicePixelRatio || 1;
    const W = innerWidth, H = innerHeight;
    if (cv.width !== Math.round(W * dpr) || cv.height !== Math.round(H * dpr)) { cv.width = Math.round(W * dpr); cv.height = Math.round(H * dpr); }
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, W, H);
    if (eff === 'NONE') return;
    const count = Math.round(12 + look.fxAmount * 228);
    const key = eff + count;
    if (key !== partsKey) {
      partsKey = key; const r = rng(eff.length * 7919 + count);
      parts = Array.from({ length: count }, () => ({ x: r(), y: r(), v: 0.6 + r() * 0.8, s: 0.55 + r() * 0.9, ph: r() * 6.2832, rot: r() * 360, hue: r() }));
    }
    const t = (now - t0) / 1000 * look.fxSpeed;
    const u = Math.min(W, H) / 400 * look.fxSize * 1.2;
    const op = look.fxOpacity;
    const tint = look.fxAccent ? look.accent : null;
    const m = 40 * u;
    const fall = (p, sp) => (((p.y + t * sp * p.v) % 1) * (H + 2 * m)) - m;
    const rise = (p, sp) => H + m - (((p.y + t * sp * p.v) % 1) * (H + 2 * m));
    const col = (c, a) => tint ? hexA(tint, a) : c.replace('A', a);
    for (const p of parts) {
      switch (eff) {
        case 'RAIN': {
          const len = 22 * u * p.s * (0.7 + look.fxSpeed * 0.3); const y = fall(p, 1.1); const x = p.x * (W + 60 * u) - 30 * u;
          ctx.strokeStyle = col('rgba(207,227,255,A)', 0.38 * op); ctx.lineWidth = 1.3 * u; ctx.lineCap = 'round';
          ctx.beginPath(); ctx.moveTo(x, y); ctx.lineTo(x - len * 0.18, y + len); ctx.stroke(); break;
        }
        case 'SNOW': {
          const y = fall(p, 0.07); const x = p.x * W + Math.sin(t * 0.9 + p.ph) * 14 * u;
          ctx.fillStyle = col('rgba(255,255,255,A)', 0.85 * op * (0.5 + p.s / 3));
          ctx.beginPath(); ctx.arc(x, y, 2.4 * u * p.s, 0, 6.2832); ctx.fill(); break;
        }
        case 'PETALS': case 'LEAVES': case 'CONFETTI': {
          const sp = eff === 'PETALS' ? 0.055 : eff === 'LEAVES' ? 0.065 : 0.11;
          const y = fall(p, sp); const x = p.x * W + Math.sin(t * 1.1 + p.ph) * 26 * u;
          const c = tint ? hexA(tint, 0.85 * op)
            : eff === 'PETALS' ? `hsla(${335 + p.hue * 25},${70 + p.hue * 20}%,85%,${0.85 * op})`
            : eff === 'LEAVES' ? `hsla(${10 + p.hue * 35},75%,${45 + p.hue * 15}%,${0.85 * op})`
            : `hsla(${p.hue * 360},85%,60%,${0.9 * op})`;
          ctx.save(); ctx.translate(x, y); ctx.rotate((p.rot + t * 70 * p.v) * Math.PI / 180); ctx.fillStyle = c;
          if (eff === 'CONFETTI') { const f = Math.max(0.15, Math.abs(Math.cos(t * 4 * p.v + p.ph))); ctx.fillRect(-3 * u * p.s * f, -5 * u * p.s, 6 * u * p.s * f, 10 * u * p.s); }
          else { const w = (eff === 'LEAVES' ? 11 : 9) * u * p.s, h = (eff === 'LEAVES' ? 5.5 : 6) * u * p.s; ctx.beginPath(); ctx.ellipse(0, 0, w / 2, h / 2, 0, 0, 6.2832); ctx.fill(); }
          ctx.restore(); break;
        }
        case 'BUBBLES': {
          const y = rise(p, 0.06); const x = p.x * W + Math.sin(t * 0.8 + p.ph) * 16 * u; const r = 7 * u * p.s;
          ctx.strokeStyle = col('rgba(191,232,255,A)', 0.45 * op); ctx.lineWidth = 1.4 * u;
          ctx.beginPath(); ctx.arc(x, y, r, 0, 6.2832); ctx.stroke();
          ctx.fillStyle = `rgba(255,255,255,${0.35 * op})`; ctx.beginPath(); ctx.arc(x - r * 0.35, y - r * 0.35, r * 0.22, 0, 6.2832); ctx.fill(); break;
        }
        case 'HEARTS': {
          const y = rise(p, 0.05); const x = p.x * W + Math.sin(t * 1.2 + p.ph) * 18 * u; const s = 16 * u * p.s;
          ctx.fillStyle = tint ? hexA(tint, 0.75 * op) : `hsla(${340 + p.hue * 20},90%,80%,${0.75 * op})`;
          ctx.beginPath(); ctx.moveTo(x, y + 0.35 * s);
          ctx.bezierCurveTo(x - 0.55 * s, y - 0.05 * s, x - 0.45 * s, y - 0.55 * s, x, y - 0.25 * s);
          ctx.bezierCurveTo(x + 0.45 * s, y - 0.55 * s, x + 0.55 * s, y - 0.05 * s, x, y + 0.35 * s); ctx.fill(); break;
        }
        case 'STARS': {
          const x = p.x * W, y = p.y * H + Math.sin(t * 0.1 + p.ph) * 4 * u;
          const a = (0.25 + 0.75 * ((Math.sin(t * 2 * p.v + p.ph) + 1) / 2)) * op; const r = 1.4 * u * p.s;
          ctx.fillStyle = col('rgba(255,246,216,A)', a); ctx.beginPath(); ctx.arc(x, y, r, 0, 6.2832); ctx.fill();
          ctx.strokeStyle = col('rgba(255,246,216,A)', a * 0.6); ctx.lineWidth = 0.8 * u;
          ctx.beginPath(); ctx.moveTo(x - r * 3, y); ctx.lineTo(x + r * 3, y); ctx.moveTo(x, y - r * 3); ctx.lineTo(x, y + r * 3); ctx.stroke(); break;
        }
        case 'FIREFLIES': {
          const x = p.x * W + Math.sin(t * 0.35 * p.v + p.ph) * 46 * u, y = p.y * H + Math.cos(t * 0.28 * p.v + p.ph * 1.3) * 46 * u;
          const a = (0.2 + 0.8 * ((Math.sin(t * 1.6 * p.v + p.ph) + 1) / 2)) * op; const r = 10 * u * p.s;
          const g = ctx.createRadialGradient(x, y, 0, x, y, r);
          g.addColorStop(0, col('rgba(217,255,102,A)', a * 0.55)); g.addColorStop(1, 'rgba(0,0,0,0)');
          ctx.fillStyle = g; ctx.beginPath(); ctx.arc(x, y, r, 0, 6.2832); ctx.fill();
          ctx.fillStyle = col('rgba(217,255,102,A)', a); ctx.beginPath(); ctx.arc(x, y, 1.6 * u * p.s, 0, 6.2832); ctx.fill(); break;
        }
      }
    }
  };
  requestAnimationFrame(frame);
}
