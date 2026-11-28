// Mi Música para PC (Windows) — proceso principal de Electron
const { app, BrowserWindow, ipcMain, shell, net, components, session } = require('electron');
const path = require('path');
const http = require('http');
const fs = require('fs');
const os = require('os');
const { autoUpdater } = require('electron-updater');

// Dirección fija: así lo que guardas (claves, playlists, apariencia) se conserva entre aperturas,
// y es la que se registra en Spotify como "Redirect URI".
const PORT = 47821;
const WEB = app.isPackaged ? path.join(process.resourcesPath, 'web') : path.join(__dirname, '..', 'web');
let win = null;
let manualCheck = false;
// La música puede empezar sola (cola, autoplay) sin que tengas que hacer clic primero
app.commandLine.appendSwitch('autoplay-policy', 'no-user-gesture-required');

// Solo una ventana de Mi Música a la vez
if (!app.requestSingleInstanceLock()) { app.quit(); }
app.on('second-instance', () => { if (win) { if (win.isMinimized()) win.restore(); win.show(); win.focus(); } });

// Servidor local con la interfaz (YouTube y Spotify necesitan una dirección http real, no un archivo)
function startServer() {
  const types = {
    '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8',
    '.png': 'image/png', '.svg': 'image/svg+xml', '.json': 'application/json', '.ico': 'image/x-icon',
  };
  return new Promise((resolve, reject) => {
    const srv = http.createServer((req, res) => {
      let p;
      try { p = decodeURIComponent(new URL(req.url, 'http://127.0.0.1').pathname); } catch { res.writeHead(400); return res.end(); }
      let file = path.normalize(path.join(WEB, p));
      if (!file.startsWith(WEB)) { res.writeHead(403); return res.end(); }
      fs.stat(file, (err, st) => {
        if (err || st.isDirectory()) file = path.join(WEB, 'index.html'); // /callback de Spotify y rutas → la app
        fs.readFile(file, (e, data) => {
          if (e) { res.writeHead(404); return res.end(); }
          res.writeHead(200, { 'Content-Type': types[path.extname(file)] || 'application/octet-stream', 'Cache-Control': 'no-cache' });
          res.end(data);
        });
      });
    });
    srv.on('error', reject);
    srv.listen(PORT, '127.0.0.1', resolve);
  });
}

function createWindow() {
  win = new BrowserWindow({
    width: 1320, height: 840, minWidth: 900, minHeight: 600,
    title: 'Mi Música', backgroundColor: '#0B0A14', autoHideMenuBar: true, show: false,
    icon: path.join(__dirname, 'build', 'icon.png'),
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true, nodeIntegration: false, sandbox: true,
      backgroundThrottling: false, // sigue con tu cola aunque la ventana esté minimizada
    },
  });
  win.once('ready-to-show', () => win.show());
  // Enlaces externos → navegador del sistema
  win.webContents.setWindowOpenHandler(({ url }) => { openExternal(url); return { action: 'deny' }; });
  win.loadURL(`http://127.0.0.1:${PORT}/`);
}

function openExternal(url) {
  if (/^(https?:|spotify:)/i.test(url)) shell.openExternal(url);
}

// ---------- puente con la interfaz ----------
ipcMain.on('hostname', (e) => { e.returnValue = os.hostname(); });
ipcMain.on('version', (e) => { e.returnValue = app.getVersion(); });
ipcMain.on('vmp', (e) => { e.returnValue = fs.existsSync(path.join(process.resourcesPath || '', 'vmp-signed.txt')); });
ipcMain.handle('open-external', (_e, url) => openExternal(url));
ipcMain.handle('open-spotify', () => shell.openExternal('spotify:').catch(() => {}));
ipcMain.handle('focus', () => { if (win) { win.show(); win.focus(); } });
// Inicio de sesión (Spotify) en una ventanita aparte: si algo falla, se cierra y la app sigue normal
let authWin = null;
ipcMain.handle('open-auth', (_e, url) => {
  if (authWin && !authWin.isDestroyed()) authWin.close();
  authWin = new BrowserWindow({
    parent: win, width: 520, height: 760, title: 'Iniciar sesión', autoHideMenuBar: true, backgroundColor: '#121212',
    webPreferences: { contextIsolation: true, nodeIntegration: false, sandbox: true },
  });
  const back = `http://127.0.0.1:${PORT}/callback`;
  const onNav = (e, u) => {
    if (u.startsWith(back)) {           // Spotify nos devuelve el código → lo procesa la ventana principal
      e.preventDefault();
      authWin.close();
      win.loadURL(u);
      win.focus();
    }
  };
  authWin.webContents.on('will-redirect', onNav);
  authWin.webContents.on('will-navigate', onNav);
  authWin.webContents.setWindowOpenHandler(({ url: u }) => { openExternal(u); return { action: 'deny' }; });
  authWin.on('closed', () => { authWin = null; });
  authWin.loadURL(url);
});
// Peticiones a Spotify/YouTube/SoundCloud/letras desde aquí (sin las limitaciones de un navegador)
ipcMain.handle('fetch', async (_e, { url, method, headers, body }) => {
  try {
    const r = await net.fetch(url, { method: method || 'GET', headers: headers || {}, body: body ?? undefined });
    return { ok: r.ok, status: r.status, text: await r.text() };
  } catch (e) {
    return { ok: false, status: 0, text: String(e && e.message || e) };
  }
});

// ---------- actualizaciones automáticas (desde el release "pc" de tu GitHub) ----------
function sendUpdate(u) { if (win && !win.isDestroyed()) win.webContents.send('update', u); }
const strip = (s) => String(s || '').replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim();
autoUpdater.autoDownload = true;
autoUpdater.autoInstallOnAppQuit = true;
autoUpdater.on('update-available', (i) => sendUpdate({ state: 'downloading', version: i.version }));
autoUpdater.on('download-progress', (p) => sendUpdate({ state: 'downloading', percent: p.percent }));
autoUpdater.on('update-downloaded', (i) => sendUpdate({ state: 'ready', version: i.version, notes: strip(i.releaseNotes) }));
autoUpdater.on('update-not-available', () => { if (manualCheck) sendUpdate({ state: 'none' }); manualCheck = false; });
autoUpdater.on('error', (e) => { sendUpdate({ state: 'error', message: String(e && e.message || e) }); manualCheck = false; });
ipcMain.handle('check-updates', () => { manualCheck = true; if (app.isPackaged) autoUpdater.checkForUpdates().catch(() => {}); else sendUpdate({ state: 'none' }); });
ipcMain.handle('install-update', () => autoUpdater.quitAndInstall(true, true));

app.whenReady().then(async () => {
  // Widevine (protección de Spotify): se descarga/actualiza sola la primera vez
  try { if (components) await components.whenReady(); } catch (e) { console.error('Widevine no disponible', e); }
  try { await startServer(); } catch (e) { console.error('No se pudo abrir el puerto', PORT, e); }
  // YouTube exige que el reproductor incrustado se identifique con la dirección de una app (no "127.0.0.1"):
  // usamos la misma identidad que la app del teléfono.
  session.defaultSession.webRequest.onBeforeSendHeaders(
    { urls: ['https://www.youtube.com/*', 'https://www.youtube-nocookie.com/*', 'https://*.googlevideo.com/*', 'https://*.ytimg.com/*'] },
    (details, cb) => {
      const h = details.requestHeaders;
      const ref = h.Referer || h.referer || '';
      if (!ref || ref.startsWith(`http://127.0.0.1:${PORT}`)) { delete h.referer; h.Referer = 'https://com.personal.mimusica/'; }
      cb({ requestHeaders: h });
    },
  );
  createWindow();
  if (app.isPackaged) {
    setTimeout(() => autoUpdater.checkForUpdates().catch(() => {}), 8000);
    setInterval(() => autoUpdater.checkForUpdates().catch(() => {}), 2 * 60 * 60 * 1000);
  }
});
app.on('window-all-closed', () => app.quit());
