// 端到端文字注入实测：activate notepad → 打字 → Ctrl+S 保存 → 外部读文件比对
// 用法: node e2e-notepad.mjs <pin> <windows文件路径>
const pin = process.argv[2];
const ws = new WebSocket("ws://localhost:8765/voicemate");
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const step = (o) => { console.log(">  " + JSON.stringify(o)); ws.send(JSON.stringify(o)); };

ws.onopen = () => step({ t: "auth", pin });

ws.onmessage = async (e) => {
  const o = JSON.parse(e.data);
  if (o.t === "auth_ok") {
    step({ t: "activate", exe: "notepad" });
    await sleep(500);
    step({ t: "text", content: "评审会改到明天上午十点" });
    await sleep(700);
    step({ t: "activate", exe: "notepad" });   // 防止中途被弹窗抢焦点
    await sleep(300);
    step({ t: "combo", mods: ["ctrl"], key: "s" });
    await sleep(1000);
    console.log("DONE_SEND");
    ws.close();
    process.exit(0);
  } else if (o.t === "activate_fail") {
    console.log("ACTIVATE_FAIL", o.exe);
  }
};

setTimeout(() => { console.log("HARD_EXIT"); process.exit(3); }, 12000);