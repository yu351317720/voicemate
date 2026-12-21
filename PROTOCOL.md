# VoiceMate 通信协议 v0.1

电脑端（PC Client）与手机端（Android/iOS Client）之间的全部契约。两端与中继服务器均以实现本文件为准。

## 1. 传输层

- WebSocket，JSON 文本帧（UTF-8），一帧一个 JSON 对象。
- **局域网模式**：电脑端监听 `0.0.0.0:8765`，手机连接 `ws://<电脑IP>:8765/voicemate`。
- **验证码模式（P1）**：手机/电脑分别连接中继 `wss://<relay>/room/<code>?role=phone|pc`，中继按角色把帧原样转发给对端。房间号即 4 位配对码：电脑端启动时以 role=pc 用同一码自动加入房间，手机端把配对码当验证码填入即可建连并鉴权。

## 2. 连接与配对（auth）

1. WebSocket 建立后，**手机端先发首帧**：
   - 首次配对：`{"t":"auth","pin":"4839"}` —— PIN 为电脑端托盘/面板当前显示的 4 位数字。
   - 已记住设备：`{"t":"auth","token":"<设备令牌>"}`。
2. 电脑端校验并回：
   - 成功：`{"t":"auth_ok","token":"<新设备令牌>","pcName":"DESKTOP-01"}` —— 手机端持久化 token，下次直连。
   - 失败：`{"t":"auth_fail","reason":"pin_mismatch"|"unknown_token"}`，随后关闭连接。
3. 心跳：任一端每 15s 发 `{"t":"ping"}`，对端回 `{"t":"pong"}`；45s 无心跳判定断线，自动重连（指数退避 1s→2s→4s→…→30s 封顶）。

## 3. 手机 → 电脑

| 消息 | 说明 |
|---|---|
| `{"t":"text","content":"..."}` | 在电脑**当前光标处**逐字键入 content（Unicode SendInput）。整条发送，不拆包。 |
| `{"t":"key","key":"<k>"}` | 功能键。k ∈ `enter` `tab` `esc` `backspace` `delete` `up` `down` `left` `right` `home` `end` `pageup` `pagedn` `f1`…`f12` |
| `{"t":"combo","mods":[...],"key":"<k>"}` | 组合键。mods 元素 ∈ `ctrl` `alt` `shift` `win`（可多个）；key 同功能键或单字符（如 `"c"` = Ctrl+C）。 |
| `{"t":"mouse_abs","fx":0.5,"fy":0.4}` | 绝对定位（镜像模式）：fx/fy ∈ 0..1，电脑端换算为屏幕像素坐标移动光标。 |
| `{"t":"mouse_rel","dx":12,"dy":-3}` | 相对位移（触控板模式）：像素增量。单次 \|dx\|,\|dy\| ≤ 200，长滑动由手机端分段发送。 |
| `{"t":"click","btn":"left","action":"a"}` | btn ∈ `left` `right` `middle`；action ∈ `down` `up` `double`（double = 快速 down/up ×2）。 |
| `{"t":"click_hold","btn":"left"}` | 锁定按键心跳：手机端三键"点亮锁定"期间每 2s 发送一次，电脑端只刷新该键的防卡键计时、不注入任何输入。 |
| `{"t":"scroll","dy":-120}` | 滚轮，正值向上。 |
| `{"t":"inject_mode","mode":"m"}` | m ∈ `type`（默认，光标处键入）\| `clipboard`（剪贴板+Ctrl+V，特殊软件降级用）。 |
| `{"t":"activate","exe":"notepad"}` | 把电脑端指定进程的主窗口带到前台（可省略 .exe）。电脑端回 `{"t":"activated","exe":...}` 或 `{"t":"activate_fail","exe":...}`。 |
| `{"t":"clear"}` | 一键清空电脑端当前聚焦的输入框：Ctrl+A 全选 → Backspace 删除。 |
| `{"t":"list_windows"}` | 请求电脑端回推活动窗口列表（见下 `windows` 帧）。 |
| `{"t":"activate_win","hwnd":123456}` | 切换到 `windows` 帧里的指定窗口：BringToFront + UIA 聚焦其第一个可编辑控件。回 `{"t":"activated","hwnd":...}` 或 `{"t":"activate_fail","hwnd":...}`。 |
| `{"t":"minimize_win","hwnd":123456}` | 最小化该窗口（手机端对当前前台窗口"再按一次"触发）。回 `{"t":"minimized","hwnd":...}` 或 `{"t":"activate_fail","hwnd":...}`。 |
| `{"t":"close_win","hwnd":123456}` | 礼貌关闭该窗口（PostMessage WM_CLOSE，不强制；有未保存内容的应用自行弹保存提示）。手机端卡片"左滑露出红色关闭标记"触发。回 `{"t":"closed","hwnd":...}` 或 `{"t":"close_fail","hwnd":...}`。 |

## 4. 电脑 → 手机

| 消息 | 说明 |
|---|---|
| `{"t":"auth_ok","token":"...","pcName":"..."}` / `{"t":"auth_fail","reason":"..."}` | 鉴权结果。 |
| `{"t":"cursor","x":960,"y":540,"screenW":1920,"screenH":1080}` | 真实光标位置，约 7Hz 推送，供手机端"电脑屏幕镜像"显示。 |
| `{"t":"foreground","exe":"chrome.exe","title":"..."}` | 前台窗口信息（P2：情境感知快捷栏）。 |
| `{"t":"windows","fg":9832872,"items":[{"hwnd":123456,"title":"...","proc":"notepad"}]}` | 活动窗口列表（响应 `list_windows`）：可见、有标题、非工具窗、非 DWM 隐藏、非本进程，最多 24 个；`fg` 为当前前台窗口 hwnd（手机端高亮"当前"卡片并用它判定再按=最小化）。 |
| `{"t":"pong"}` | 心跳应答。 |

## 5. 约定与边界

- 坐标体系：电脑端使用 Windows 屏幕像素坐标（`GetCursorPos` 同源）；`fx/fy` 为相对屏幕宽高的比例，多屏时以**主屏**为基准（P2 扩展多屏）。
- 文字注入默认 `type`：UTF-16 逐字符 `KEYEVENTF_UNICODE` 的 down/up 序列；目标程序为管理员权限时电脑端也需管理员运行，否则提示降级为 `clipboard`。
- 长文本：单帧上限 64KB；超出由手机端分段发送（每段间隔 ≥30ms，避免按键队列溢出）。
- 可靠性：所有注入消息电脑端按到达顺序执行；`click down` 与 `click up` 必须成对，电脑端对悬空的 down 在 5s 后自动补 up（防卡键）。手机端"锁定按键"（点亮）与拖拽中会发 `click_hold` 心跳 / 持续移动消息续约计时，因此长时间按住不会被误杀；收到 `mouse_rel` / `scroll` 同样视为该 down 仍然活跃。
- 安全：LAN 模式 PIN 配对后发长期 token；中继模式验证码 5 分钟刷新、仅用于握手，之后走同一 token 体系；可选端到端加密（P3）。