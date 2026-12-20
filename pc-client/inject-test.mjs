// 文字注入实测：连接 → 鉴权 → 发文字到前台应用 → Ctrl+A / Ctrl+C（外部读剪贴板比对）
// 用法: node inject-test.mjs <pin>
const pin = process.argv[2];
const ws = new WebSocket("ws://localhost:8765/voicemate");
const hardExit = setTimeout(() => { console.log("HARD_EXIT"); process.exit(3); }, 9000);

ws.onopen = () => {
  console.log("open");
  ws.send(JSON.stringify({ t: "auth", pin }));
};
ws.onmessage = (e) => {
  const o = JSON.parse(e.data);
  if (o.t === "auth_ok") {
    console.log("auth_ok");
    ws.send(JSON.stringify({ t: "activate", exe: "notepad" }));
    setTimeout(() => {
      console.log("type");
      ws.send(JSON.stringify({ t: "text", content: "评审会改到明天上午十点" }));
    }, 500);
    setTimeout(() => {
      console.log("ctrl+a");
      ws.send(JSON.stringify({ t: "combo", mods: ["ctrl"], key: "a" }));
    }, 700);
    setTimeout(() => {
      console.log("ctrl+c");
      ws.send(JSON.stringify({ t: "combo", mods: ["ctrl"], key: "c" }));
    }, 1200);
    setTimeout(() => {
      clearTimeout(hardExit);
      ws.close();
      process.exit(0);
    }, 2100);
  } else if (o.t === "auth_fail") {
    console.log("auth_fail", o.reason);
    process.exit(2);
  }
};
ws.onerror = () => { console.log("WS_ERR"); process.exit(1); };