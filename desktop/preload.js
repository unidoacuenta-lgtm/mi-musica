// Funciones de escritorio disponibles para la interfaz (window.mimusica)
const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('mimusica', {
  hostname: ipcRenderer.sendSync('hostname'),
  version: ipcRenderer.sendSync('version'),
  widevine: () => ipcRenderer.sendSync('wv'),
  vmp: ipcRenderer.sendSync('vmp'),
  fetch: (url, opts) => ipcRenderer.invoke('fetch', { url, ...(opts || {}) }),
  openExternal: (url) => ipcRenderer.invoke('open-external', url),
  openSpotify: () => ipcRenderer.invoke('open-spotify'),
  openAuth: (url) => ipcRenderer.invoke('open-auth', url),
  openSoundCloud: (url) => ipcRenderer.invoke('open-soundcloud', url),
  onSoundCloudPick: (cb) => ipcRenderer.on('sc-pick', (_e, p) => cb(p)),
  focus: () => ipcRenderer.invoke('focus'),
  checkUpdates: () => ipcRenderer.invoke('check-updates'),
  installUpdate: () => ipcRenderer.invoke('install-update'),
  onUpdate: (cb) => ipcRenderer.on('update', (_e, u) => cb(u)),
});
