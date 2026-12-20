/**
 * VoiceMate 中继服务器（验证码模式）。
 *
 * - 电脑端连接 ws://host:PORT/room/<code>?role=pc 注册房间（code 为 6 位数字）。
 * - 手机端连接 ws://host:PORT/room/<code>?role=phone 加入同一房间。
 * - 两端各自只与中继保持一条连接，中继把帧原样转发给对端。
 * - 房间空闲 10 分钟回收；验证码有效期由电脑端控制（刷新即换房号）。
 */
'use strict';

const http = require('http');
const { WebSocketServer } = require('ws');
const crypto = require('crypto');

const PORT = Number(process.env.PORT || 8790);
const ROOM_TTL_MS = 10 * 60 * 1000;

/** rooms: Map<code, { pc: ws|null, phone: ws|null, lastActive: number }> */
const rooms = new Map();

function log(...args) {
  console.log(`[${new Date().toISOString()}]`, ...args);
}

function getRoom(code) {
  let room = rooms.get(code);
  if (!room) {
    room = { pc: null, phone: null, lastActive: Date.now() };
    rooms.set(code, room);
    log(`room created: ${code}`);
  }
  room.lastActive = Date.now();
  return room;
}

function peerOf(room, ws) {
  return ws === room.pc ? room.phone : room.pc;
}

function send(ws, obj) {
  if (ws && ws.readyState === ws.OPEN) {
    ws.send(typeof obj === 'string' ? obj : JSON.stringify(obj));
  }
}

const server = http.createServer((req, res) => {
  if (req.url === '/health') {
    res.writeHead(200, { 'content-type': 'application/json' });
    res.end(JSON.stringify({
      ok: true,
      rooms: rooms.size,
      codes: [...rooms.keys()],
    }));
    return;
  }
  res.writeHead(404);
  res.end();
});

const wss = new WebSocketServer({ server });

wss.on('connection', (ws, req) => {
  const url = new URL(req.url, `http://${req.headers.host || 'localhost'}`);
  const match = url.pathname.match(/^\/room\/(\d{4,8})$/);
  if (!match) {
    send(ws, { t: 'relay_error', reason: 'bad_path', expect: '/room/<code>' });
    ws.close();
    return;
  }
  const code = match[1];
  const role = url.searchParams.get('role') === 'pc' ? 'pc' : 'phone';
  const room = getRoom(code);

  // 同角色旧连接踢掉（电脑端重连 / 手机端重连）
  const slot = role === 'pc' ? 'pc' : 'phone';
  if (room[slot] && room[slot] !== ws && room[slot].readyState !== ws.CLOSED) {
    send(room[slot], { t: 'relay_replaced', role });
    try { room[slot].close(); } catch { /* ignore */ }
  }
  room[slot] = ws;
  ws.__voicemate = { code, role };

  log(`connected: role=${role} code=${code} (${peerOf(room, ws) ? 'peer online' : 'waiting peer'})`);
  send(ws, { t: 'relay_joined', code, role, peerOnline: !!peerOf(room, ws) });

  // 通知对端
  send(peerOf(room, ws), { t: 'relay_peer_online', role });

  ws.on('message', (data) => {
    room.lastActive = Date.now();
    const peer = peerOf(room, ws);
    if (peer && peer.readyState === ws.OPEN) {
      peer.send(data.toString());
    }
    // 对端不在线时丢弃（首帧 auth 由两端重试机制兜底）
  });

  ws.on('close', () => {
    const meta = ws.__voicemate;
    if (meta && room[meta.role === 'pc' ? 'pc' : 'phone'] === ws) {
      room[meta.role === 'pc' ? 'pc' : 'phone'] = null;
    }
    log(`disconnected: role=${meta?.role} code=${meta?.code}`);
    send(peerOf(room, ws), { t: 'relay_peer_offline', role: meta?.role });
  });

  ws.on('error', () => { /* close 事件会处理 */ });
});

// 空闲房间回收
setInterval(() => {
  const now = Date.now();
  for (const [code, room] of rooms) {
    const empty = !room.pc || !room.phone;
    if (empty && now - room.lastActive > ROOM_TTL_MS) {
      rooms.delete(code);
      log(`room recycled: ${code}`);
    }
  }
}, 60 * 1000);

server.listen(PORT, () => {
  log(`VoiceMate relay listening on :${PORT}`);
});