// Arranque de Mi Música para PC
import { state, set, toast } from './store.js';
import { spotify } from './services.js';
import { initPlayers } from './player.js';
import { initUI } from './ui.js';
import { applyLook, loadPhoto, startEffects } from './look.js';
import { loadRecs } from './controller.js';

async function main() {
  applyLook();
  loadPhoto();
  startEffects();
  // ¿Volvemos del inicio de sesión de Spotify?
  try {
    if (await spotify.handleRedirect()) { toast('Spotify conectado ✔'); set({ view: 'home', spotifyNeedsRelogin: false }); }
  } catch (e) { toast(e.message); }
  initUI();
  initPlayers();
  loadRecs();
  window.addEventListener('online', () => loadRecs());
}
main();
