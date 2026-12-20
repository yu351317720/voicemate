# VoiceMate iOS 客户端

与安卓端同一套产品标准的全功能 iOS 客户端（SwiftUI，iOS 17+），通过仓库根
`PROTOCOL.md` 定义的 WebSocket 协议与电脑端通信。

## 功能对照（与安卓端一致）

- 连接页：局域网（IP 直连）/ 验证码（中继）两种模式；📷 扫码连接（AVFoundation 识别
  电脑面板二维码 `voicemate://host:port/voicemate?pin=xxxx` 自动填地址与配对码）；
  4 位 PIN 配对后令牌持久化免配直连；断线指数退避自动重连（1s→…→30s 封顶）。
- 连接后底部两菜单：**鼠标控制** / **程序控制**。
- 鼠标控制：电脑屏幕光标镜像；鼠标形触控区手势（与安卓同一状态机）——
  单指滑动=相对移动光标、点按=左键、快速双击=右键、双指点按=右键、双指滑动=滚轮、
  按住满 1s（震动提示）再滑=按住左键拖拽选中；三键 + 灵敏度（缩放移动速度）+
  语音输入行（清空 / 发送；空输入 = 回车）。
- 程序控制：电脑窗口卡片列表（彩色首字母头像 + 标题 + 进程名）；前台窗口绿色高亮 +
  「当前」标记；第一下点按=激活并聚焦输入框，再按当前窗口=最小化；操作后自动刷新；
  语音输入 / 发送 / 清空。
- 各页最下端 GitHub 页脚（点击跳转仓库）。

## 构建与运行（需要 Mac + Xcode 15+）

本目录是标准 Xcode 工程（`VoiceMateiOS.xcodeproj`，scheme `VoiceMateiOS`，
bundle id `cn.voicemate.ios`）。在 Mac 上：

```bash
open ios-client/VoiceMateiOS.xcodeproj     # 或直接在 Xcode 打开
# 选择你的签名 Team 后 ⌘R 运行到真机/模拟器
```

或命令行：

```bash
cd ios-client
xcodebuild -project VoiceMateiOS.xcodeproj -scheme VoiceMateiOS \
  -destination 'generic/platform=iOS' build
```

注意：

- 相机权限说明已写入工程（`INFOPLIST_KEY_NS_CAMERA_USAGE_DESCRIPTION`），扫码功能可用。
- 真机运行需要 Apple 开发者签名（Xcode → Signing & Capabilities → Team）。
- 模拟器调试时电脑地址填 `10.0.2.2`（与安卓模拟器约定一致）；局域网模式填电脑 IP。
- 全部源码集中在 `VoiceMateiOS/` 下两个 Swift 文件（`VoiceMateiOSApp.swift` 协议+客户端、
  `ContentView.swift` 全部界面），便于无 Xcode 环境审阅与移植。