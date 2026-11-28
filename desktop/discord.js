// Discord: muestra en tu perfil lo que suena en Mi Música ("Escuchando Mi Música").
// Habla con la app de Discord de la PC por su canal local (IPC); no usa internet ni tu cuenta.
const net = require('net');
const path = require('path');

let sock = null, clientId = '', ready = false, pending = null, retry = null, nonce = 0, status = 'off';
const onStatus = new Set();
const setStatus = (s) => { status = s; onStatus.forEach((f) => f(s)); };

function pipePath(i) {
  if (process.platform === 'win32') return `\\\\?\\pipe\\discord-ipc-${i}`;
  const dir = process.env.XDG_RUNTIME_DIR || process.env.TMPDIR || process.env.TMP || '/tmp';
  return path.join(dir, `discord-ipc-${i}`);
}

function send(op, data) {
  if (!sock) return;
  const body = Buffer.from(JSON.stringify(data));
  const head = Buffer.alloc(8);
  head.writeInt32LE(op, 0); head.writeInt32LE(body.length, 4);
  sock.write(Buffer.concat([head, body]));
}

function connect(i = 0) {
  if (!clientId || sock) return;
  const s = net.createConnection(pipePath(i));
  let buf = Buffer.alloc(0);
  s.once('connect', () => { sock = s; send(0, { v: 1, client_id: clientId }); });
  s.on('data', (d) => {
    buf = Buffer.concat([buf, d]);
    while (buf.length >= 8) {
      const len = buf.readInt32LE(4);
      if (buf.length < 8 + len) break;
      const op = buf.readInt32LE(0);
      let msg = null; try { msg = JSON.parse(buf.slice(8, 8 + len).toString()); } catch {}
      buf = buf.slice(8 + len);
      if (op === 1 && msg?.evt === 'READY') { ready = true; setStatus('ok'); if (pending !== null) push(pending); }
      else if (op === 1 && msg?.evt === 'ERROR') setStatus('error: ' + (msg.data?.message || ''));
      else if (op === 2) { setStatus('error: ' + (msg?.message || 'Discord rechazó la conexión (¿ID correcto?)')); }
    }
  });
  s.on('error', () => {
    s.destroy();
    if (!sock && i < 9) return connect(i + 1);          // probar los otros canales de Discord
    if (!sock) { setStatus('closed'); schedule(); }
  });
  s.on('close', () => { if (sock === s) { sock = null; ready = false; setStatus('closed'); schedule(); } });
}

function schedule() { clearTimeout(retry); if (clientId) retry = setTimeout(() => connect(0), 20000); }

function push(activity) {
  pending = activity;
  if (!ready) { connect(0); return; }
  send(1, { cmd: 'SET_ACTIVITY', args: { pid: process.pid, activity: activity || null }, nonce: String(++nonce) });
}

module.exports = {
  configure(id) {
    id = String(id || '').trim();
    if (id === clientId) return;
    clientId = id;
    if (sock) { try { sock.destroy(); } catch {} sock = null; ready = false; }
    clearTimeout(retry);
    if (clientId) connect(0); else setStatus('off');
  },
  /** t = { title, artist, art, source, playing, positionMs, durationMs } o null para quitar */
  update(t) {
    if (!clientId) return;
    if (!t || !t.playing) return push(null);
    const now = Date.now();
    const act = {
      type: 2, // "Escuchando"
      details: String(t.title || 'Mi Música').slice(0, 120),
      state: String(t.artist || ' ').slice(0, 120).padEnd(2, ' '),
      assets: {
        large_image: t.art && /^https:\/\//.test(t.art) ? t.art : undefined,
        large_text: `Desde ${t.source || 'Mi Música'}`.slice(0, 120),
      },
      instance: false,
    };
    if (t.durationMs > 0) act.timestamps = { start: now - (t.positionMs || 0), end: now - (t.positionMs || 0) + t.durationMs };
    if (t.link) act.buttons = [{ label: 'Escuchar', url: t.link }];
    push(act);
  },
  status: () => status,
  onStatus: (f) => onStatus.add(f),
};
