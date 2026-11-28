// Discord: manda a la app de PC lo que suena para mostrar "Escuchando Mi Música" en tu perfil.
import { state, current, prefs, subscribe, SOURCES } from './store.js';

const dc = window.mimusica?.discord || null;
export const discordAvailable = !!dc;
export let discordStatus = dc ? dc.status() : 'off';

const linkOf = (t) => t.source === 'SPOTIFY' ? `https://open.spotify.com/track/${t.ref.split(':').pop()}`
  : t.source === 'YOUTUBE' ? `https://www.youtube.com/watch?v=${t.ref}` : /^https:\/\//.test(t.ref) ? t.ref : null;

let last = '', lastPos = 0, lastAt = 0;
function sync(force = false) {
  if (!dc) return;
  if (!prefs.get('discordOn', false)) { if (last) { dc.update(null); last = ''; } return; }
  const t = current();
  const playing = !!(t && state.playing);
  // Solo avisar cuando cambia la canción, play/pausa, la duración o si adelantaste (no cada segundo)
  const key = playing ? `${t.ref}|${state.durationMs}` : 'off';
  const expected = lastPos + (performance.now() - lastAt);
  const jumped = playing && Math.abs(state.positionMs - expected) > 4000;
  if (!force && key === last && !jumped) return;
  last = key; lastPos = state.positionMs; lastAt = performance.now();
  dc.update(playing ? {
    title: t.title, artist: t.artist, art: t.artworkHd || t.artwork, source: SOURCES[t.source]?.label,
    playing: true, positionMs: state.positionMs, durationMs: state.durationMs, link: linkOf(t),
  } : null);
}

export function setDiscordId(id) { prefs.set('discordId', (id || '').trim()); dc?.configure(prefs.get('discordId', '')); sync(true); }
export function setDiscordOn(on) {
  prefs.set('discordOn', on);
  dc?.configure(on ? prefs.get('discordId', '') : '');
  last = ''; sync(true);
}

export function initDiscord(onChange) {
  if (!dc) return;
  dc.onStatus((s) => { discordStatus = s; if (s === 'ok') { last = ''; sync(true); } onChange?.(); });
  if (prefs.get('discordOn', false)) dc.configure(prefs.get('discordId', ''));
  subscribe(() => sync());
}
