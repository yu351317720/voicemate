// 中继服务器联调测试：pc 与 phone 加入同一房间，phone 发文字，pc 应收原样转发
// 用法: node relay-test.mjs [port]
const port = process.argv[2] || "8790";
const code = "483921";

const pc = new WebSocket(`ws://localhost:${port}/room/${code}?role=pc`);
const phone = new WebSocket(`ws://localhost:${port}/room/${code}?role=phone`);

pc.onopen = () => console.log("pc  -> room online");
pc.onmessage = (e) => {
  const o = JSON.parse(e.data);
  console.log("pc   <-", JSON.stringify(o).slice(0, 100));
  if (o.t === "text") {
    console.log("RELAY_OK");
    process.exit(0);
  }
};

phone.onopen = () => {
  console.log("phone -> room online");
  setTimeout(() => phone.send(JSON.stringify({ t: "text", content: "中继转发测试 ✓" })), 300);
};
phone.onmessage = (e) => console.log("phone <-", JSON.parse(e.data).t);

setTimeout(() => { console.log("RELAY_TIMEOUT"); process.exit(2); }, 6000);