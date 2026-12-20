// 电脑端冒烟测试：连接 → PIN 鉴权 → 发文字/鼠标消息 → 观察回包
// 用法: node smoke-test.mjs <pin> [host]
const pin = process.argv[2] || "0000";
const host = process.argv[3] || "localhost";
const url = `ws://${host}:8765/voicemate`;

const ws = new WebSocket(url);
const timeout = setTimeout(() => { console.log("TIMEOUT"); ws.close(); process.exit(1); }, 8000);

ws.onopen = () => {
  console.log("-> connected", url);
  ws.send(JSON.stringify({ t: "auth", pin }));
};

let sawCursor = false;
let cursorFrames = 0;
ws.onmessage = (e) => {
  const o = JSON.parse(e.data);
  if (o.t !== "cursor") console.log("<-", JSON.stringify(o).slice(0, 120));
  if (o.t === "auth_ok") {
    ws.send(JSON.stringify({ t: "text", content: "VoiceMate 冒烟测试 ✓ 中文与符号" }));
    ws.send(JSON.stringify({ t: "mouse_abs", fx: 0.5, fy: 0.4 }));
    ws.send(JSON.stringify({ t: "click", btn: "left", action: "down" }));
    ws.send(JSON.stringify({ t: "click", btn: "left", action: "up" }));
    ws.send(JSON.stringify({ t: "combo", mods: ["ctrl"], key: "s" }));
  }
  if (o.t === "cursor") {
    sawCursor = true;
    if (++cursorFrames === 3) ws.close();
  }
};

ws.onclose = () => {
  clearTimeout(timeout);
  console.log(sawCursor ? "SMOKE_OK (auth + text + mouse + cursor mirror)" : "SMOKE_PARTIAL (no cursor frame)");
  process.exit(sawCursor ? 0 : 2);
};
ws.onerror = (e) => { console.log("WS_ERROR", e.message || ""); };