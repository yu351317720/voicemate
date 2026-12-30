/**
 * 手机端扫码解析逻辑自测（与 Android ConnectScreen.onQrScanned 同一套正则）。
 * 用法：node qr-parse-test.mjs
 */
const cases = [
  // 局域网旧格式
  'voicemate://192.168.0.100:8765/voicemate?pin=9221',
  // 公网格式（cpolar https 隧道 → wss）
  'voicemate://wss://demo-cpolar-test.cpolar.top/voicemate?pin=5KYDPVA7',
  // 公网格式（cpolar http 隧道 → ws）
  'voicemate://ws://abc.cpolar.top:8080/voicemate?pin=K7M2A3F9',
  // 公网格式（带端口）
  'voicemate://wss://abc.cpolar.top:8443/voicemate?pin=K7M2A3F9',
  // 无 pin
  'voicemate://192.168.0.100:8765/voicemate',
  // 非法
  'https://example.com',
];

// 与 Kotlin 相同的解析规则
const re = /^voicemate:\/\/([^?]+)(?:\?pin=([A-Za-z0-9]{4,16}))?$/;

for (const raw of cases) {
  const text = raw.trim();
  const m = re.exec(text);
  if (!m) { console.log(`✗ 不识别: ${raw}`); continue; }
  const target = m[1];
  const pin = m[2] ?? '';
  let url;
  if (/^wss?:\/\//i.test(target)) {
    const wsUrl = target.endsWith('/voicemate') ? target : `${target}/voicemate`;
    const savedHost = wsUrl.split('://')[1].split('/')[0];
    const port = savedHost.includes(':') ? savedHost.split(':')[1] : '443';
    url = wsUrl;
    console.log(`✓ 完整URL  host=${savedHost} port=${port} pin=${pin || '(无)'} → ${url}`);
  } else {
    const hp = /^([^:/]+)(?::(\d+))?/.exec(target);
    const h = hp[1];
    const p = hp[2] || '8765';
    url = `ws://${h}:${p}/voicemate`;
    console.log(`✓ 旧格式    host=${h} port=${p} pin=${pin || '(无)'} → ${url}`);
  }
}
