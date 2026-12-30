/**
 * 公网鉴权自测：错误 PIN → 连续失败触发限流 → 强码配对成功。
 * 用法：node public-auth-test.mjs <host:port> <pin> <strongPin> [publicMode]
 */
import { WebSocket } from 'ws';

const target = process.argv[2] || '127.0.0.1:8765';
const pin = process.argv[3] || '0000';
const strong = process.argv[4] || '';
const publicMode = (process.argv[5] || 'false') === 'true';

const url = `ws://${target}/voicemate`;

function attempt(code) {
  return new Promise((resolve) => {
    const ws = new WebSocket(url);
    const timer = setTimeout(() => { try { ws.close(); } catch {} resolve('timeout'); }, 4000);
    ws.on('open', () => ws.send(JSON.stringify({ t: 'auth', pin: code })));
    ws.on('message', (raw) => {
      const msg = JSON.parse(raw.toString());
      if (msg.t === 'auth_ok') {
        clearTimeout(timer); ws.close();
        resolve(`auth_ok token=${(msg.token || '').slice(0, 8)}…`);
      } else if (msg.t === 'auth_fail') {
        clearTimeout(timer); ws.close();
        resolve(`auth_fail reason=${msg.reason}${msg.retryAfter ? ` retryAfter=${msg.retryAfter}s` : ''}`);
      }
    });
    ws.on('error', (e) => { clearTimeout(timer); resolve(`error ${e.message}`); });
  });
}

console.log(`目标 ${url}  公网模式=${publicMode}`);
console.log(`1) 错误 PIN      -> ${await attempt('9999')}`);
console.log(`2) 错误 PIN      -> ${await attempt('9999')}`);
console.log(`3) 错误 PIN      -> ${await attempt('9999')}`);
console.log(`4) 错误 PIN      -> ${await attempt('9999')}`);
console.log(`5) 错误 PIN(应触发限流) -> ${await attempt('9999')}`);
console.log(`6) 正确 PIN(应仍被锁)   -> ${await attempt(pin)}`);
if (publicMode && strong) {
  console.log(`7) 强码配对      -> ${await attempt(strong)}`);
} else {
  console.log(`7) 正确 PIN      -> ${await attempt(pin)}`);
}
console.log('(限流窗口 60s，等待后可再次用正确码配对)');
