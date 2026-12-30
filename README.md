# VoiceMate 语音伴侣

把手机变成台式机的「无线控制座舱」：用系统输入法说话 → 文字自动出现在电脑光标处；手机同时可以当鼠标用。目标是完全替代电脑的键盘和鼠标（iOS 暂缓，先做 Windows + Android）。

## 仓库结构

```
voicemate/
├── PROTOCOL.md          # 手机 ↔ 电脑 通信协议（两端共同契约）
├── pc-client/           # 电脑端（C# .NET 8 WinForms 托盘程序）
│   ├── VoiceMate.Pc/    #   托盘 + WebSocket 服务 + SendInput 键鼠注入
│   └── smoke-test.mjs   #   冒烟测试（node smoke-test.mjs <pin>）
├── android-client/      # 安卓端（Kotlin + Jetpack Compose）
└── relay-server/        # 验证码模式中继服务器（Node.js + ws）
    └── relay-test.mjs   #   中继联调测试
```

界面原型（可视化）：仓库根目录 `../ui-prototype.html`，浏览器打开。

## 电脑端（pc-client）

- 托盘常驻：状态图标 + 右键菜单（连接面板 / 重新生成配对码 / 复制局域网地址 / 退出）。
- 连接面板底部内嵌扫码连接二维码：手机扫一下自动填入电脑地址与配对码（`voicemate://host:port/voicemate?pin=xxxx`）。
- 局域网模式：监听 `0.0.0.0:8765`，路径 `/voicemate`；手机用 PIN 配对后免配直连。
- 文字注入：默认在光标处逐字键入（Unicode SendInput，中文无损）；可切换剪贴板+Ctrl+V 降级模式。
- 鼠标注入：绝对定位（镜像）与相对位移（触控板）、三键点击、滚轮；光标位置约 7Hz 回推手机做镜像显示。
- 需要管理员权限运行（绑定 `+` 前缀 + 注入管理员程序）；非管理员开发机自动退化为 localhost 绑定。

构建与运行：

```bash
dotnet build voicemate/pc-client/VoiceMate.Pc        # 编译
# 正式使用（带托盘，需管理员）：
voicemate/pc-client/VoiceMate.Pc/bin/Debug/net8.0-windows/VoiceMate.Pc.exe
# 无托盘调试：
dotnet voicemate/pc-client/VoiceMate.Pc/bin/Debug/net8.0-windows/VoiceMate.Pc.dll --server-only
```

配置与日志：`%APPDATA%/VoiceMate/config.json`（端口/PIN/设备令牌）、`voice.log`。

## 安卓端（android-client）

- 连接页：局域网（填电脑地址，模拟器填 `10.0.2.2`）/ 验证码（中继地址 + 4 位码，即配对码）；支持 📷 扫码连接（扫电脑面板上的二维码自动填地址与配对码）；地址框也可直接填 `wss://域名`（公网/内网穿透场景）；首次 PIN 配对后记住设备；断线后按指数退避自动重连（1s→2s→4s→…→30s 封顶）。
- **公网访问（跨网络，配合 cpolar 等内网穿透）**：托盘菜单「公网访问（跨网络）…」→ 填入 cpolar 公网地址（如 `https://xxxx.cpolar.top`）→ 得到一张公网二维码，手机在外网用流量扫码即可连接。公网模式改用 **8 位强码**（比 4 位 PIN 抗爆破）并对鉴权失败**限流**（同一 IP 连续 5 次失败锁 60 秒）。TLS 在穿透工具边缘终止，电脑端本地仍是明文 HTTP，无需额外配置。
- 连接后底部两个菜单：
  - **鼠标控制**：电脑屏幕光标镜像 + 鼠标形触控区（**相对移动**：按下不跳光标，滑动从当前光标继续）—— 单指滑动=移动光标、点按=左键、快速双击=右键、双指点按=右键、双指滑动=滚轮、第二下按住约 1 秒再滑=按住左键拖拽选中；**三键为锁定式**（左·中·右，点亮=该键按住中、再点松开）：点亮左键+滑动=拖拽窗口、点亮中键+滑动=滚动、点亮右键+滑动=框选（锁定期间每 2s 发 `click_hold` 心跳，不会被电脑端 5s 防卡键误释放）；另有灵敏度（缩放移动速度）+ 底部语音输入发送行。
  - **程序控制**：电脑窗口卡片列表（彩色首字母头像 + 标题 + 进程名）装在一个**圆角边框框**里（约 4 个一屏，框内最下方有两个**向上箭头**提示可继续上滑，第 5 个起在框内滚动查看）；**单击 = 选中并在电脑端激活置顶**（列表排序保持不变）、**双击当前窗口 = 最小化**、**向左滑 = 露出红色「✕ 关闭」块**（与卡片等高，左侧竖直分割、右侧圆角）；下方语音文字输入 / 发送 / 清空。
- 各页最下端页脚：GitHub 地址 + 点赞提示，点击跳转仓库。

构建（需 Android SDK 35 + JDK 17 + Gradle 8.x）：

```bash
cd voicemate/android-client
gradle :app:assembleDebug        # 或工具链就绪后用插件 android_build_app
```

## 中继服务器（relay-server）

验证码模式：电脑与手机各连 `ws://host:8790/room/<code>?role=pc|phone`，中继按房间原样转发。验证码即房间号，电脑端刷新验证码 = 换房间。

```bash
cd voicemate/relay-server && npm install && node server.js
node relay-test.mjs              # 联调自检
```

## 当前进度

- [x] 协议定义（PROTOCOL.md，含 activate 消息）
- [x] 电脑端：托盘 + WS 服务 + 键鼠注入 + 光标镜像回推（冒烟 + 记事本注入实测通过）
- [x] 安卓端：三页面 + WS 客户端（APK 编译通过，模拟器运行）
- [x] 中继服务器 + 联调测试（通过）
- [x] **端到端联调（模拟器实测）**：PIN 配对 → 手机发文字 → 记事本落盘；手机触控板滑动 → 电脑光标实时移动；光标镜像 7Hz 回推手机
- [x] **两菜单导航 + 卡片式窗口列表 + 触控板手势修复 + 窗口切换聚焦 + 断线自动重连**（真机实测：点窗口卡片切换并收到手机文字；点按=左键、长按拖拽、单指滑动均验证通过）
- [ ] 电脑端中继模式接入（`--relay` 参数，让验证码模式走通电脑端）
- [ ] 控制键层、窗口面板、情境快捷栏（P2）
- [ ] Android 系统级 HID 兜底模式（P3，补登录屏/UAC 盲区）
- [x] iOS 客户端源码（SwiftUI 全功能移植：连接/扫码/两菜单/手势触控区/窗口卡片/语音输入；待 Mac + Xcode 编译验证）
- [x] **v0.2.0 release 安装包**：桌面端自包含单文件 exe + 安卓签名 release APK（见 GitHub Release 与 `release/` 目录、桌面副本）

## 已知环境注意事项

- `adb shell input text` 不支持中文（会 NPE）；中文注入请用电脑端链路或剪贴板验证。
- 记事本注入后需 Ctrl+S 才落盘，自动化验证要补发 Ctrl+S。
- 非管理员 shell 下 HttpListener 只能绑 localhost/127.0.0.1；正式 exe（manifest requireAdministrator）绑 `+` 后局域网可达。
- 软键盘会遮挡弹窗确认按钮，自动化操作时先收键盘再点确认。