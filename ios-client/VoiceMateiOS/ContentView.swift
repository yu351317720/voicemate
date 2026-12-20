import SwiftUI
import AVFoundation

// 全局配色：靛蓝主色 + 石板灰中性色（与安卓端 AppColorScheme 一致）
let VMIndigo = Color(red: 0.31, green: 0.275, blue: 0.898)
let VMGray = Color(red: 0.58, green: 0.64, blue: 0.72)
let VMGreen = Color(red: 0.02, green: 0.59, blue: 0.41)
let VMBorder = Color(red: 0.886, green: 0.91, blue: 0.945)

// MARK: - 根视图：连接页 或 两菜单主视图

struct ContentView: View {
    @StateObject private var model = AppModel()

    var body: some View {
        Group {
            if case .connected = model.client.state {
                VStack(spacing: 0) {
                    Group {
                        if model.tab == 0 { MouseView(model: model) }
                        else { ProgramView(model: model) }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    BottomBar(model: model)
                }
            } else {
                ConnectView(model: model)
            }
        }
        .tint(VMIndigo)
    }
}

// MARK: - 底部两菜单：鼠标控制 / 程序控制

struct BottomBar: View {
    @ObservedObject var model: AppModel

    var body: some View {
        HStack(spacing: 0) {
            tabBtn(0, "computermouse.fill", "鼠标控制")
            tabBtn(1, "macwindow", "程序控制")
        }
        .padding(.vertical, 6)
        .background(Color(red: 0.965, green: 0.965, blue: 0.99))
    }

    @ViewBuilder
    private func tabBtn(_ idx: Int, _ icon: String, _ label: String) -> some View {
        let selected = model.tab == idx
        Button { model.tab = idx } label: {
            VStack(spacing: 2) {
                Image(systemName: icon).font(.system(size: 20))
                Text(label).font(.system(size: 11))
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 4)
            .background(selected ? Color(red: 0.88, green: 0.90, blue: 1.0) : .clear, in: Capsule())
            .foregroundStyle(selected ? VMIndigo : VMGray)
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 状态条（已连接徽标 + 断开）

struct StatusRow: View {
    @ObservedObject var model: AppModel
    let title: String

    var body: some View {
        HStack {
            Text("● 已连接 · \(title)")
                .font(.system(size: 13))
                .foregroundStyle(VMGreen)
                .padding(.horizontal, 10).padding(.vertical, 5)
                .background(Color(red: 0.925, green: 0.992, blue: 0.965), in: Capsule())
            Spacer()
            Button("断开") { model.client.disconnect() }
                .font(.system(size: 12))
                .foregroundStyle(VMIndigo)
        }
    }
}

// MARK: - GitHub 页脚

struct GitHubFooter: View {
    var body: some View {
        Button {
            if let u = URL(string: "https://github.com/yu351317720/voicemate") {
                UIApplication.shared.open(u)
            }
        } label: {
            VStack(spacing: 2) {
                Text("github.com/yu351317720/voicemate")
                Text("如果帮到你，去 GitHub 点个 ⭐ 赞吧，谢谢！")
            }
            .font(.system(size: 11))
            .foregroundStyle(VMGray)
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 连接页：局域网（IP 直连）/ 验证码（中继）+ 扫码 + 配对码

struct ConnectView: View {
    @ObservedObject var model: AppModel
    @State private var tab = 0
    @State private var host = UserDefaults.standard.string(forKey: "last_host") ?? ""
    @State private var port = UserDefaults.standard.string(forKey: "last_port") ?? "8765"
    @State private var relayHost = UserDefaults.standard.string(forKey: "relay_host") ?? "10.0.2.2:8790"
    @State private var code = ""
    @State private var pin = ""
    @State private var showPin = false
    @State private var showScan = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("语音伴侣").font(.system(size: 30, weight: .bold))
                Text(statusText)
                    .font(.system(size: 13))
                    .foregroundStyle(model.client.state is ConnState.Connected ? VMGreen : VMGray)
                Picker("", selection: $tab) {
                    Text("局域网").tag(0)
                    Text("验证码").tag(1)
                }
                .pickerStyle(.segmented)
                .labelsHidden()

                Button { showScan = true } label: {
                    Label("扫码连接（自动填地址与配对码）", systemImage: "qrcode.viewfinder")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)

                if tab == 0 {
                    TextField("电脑地址（模拟器填 10.0.2.2）", text: $host)
                        .textFieldStyle(.roundedBorder).autocapitalization(.none)
                    TextField("端口", text: $port)
                        .textFieldStyle(.roundedBorder).keyboardType(.numberPad)
                    Button("连接") { connectLAN() }
                        .buttonStyle(.borderedProminent).frame(maxWidth: .infinity)
                    Text("首次连接会要求输入电脑托盘显示的 4 位配对码；之后自动记住该电脑。")
                        .font(.system(size: 12)).foregroundStyle(VMGray)
                } else {
                    TextField("中继服务器地址", text: $relayHost)
                        .textFieldStyle(.roundedBorder).autocapitalization(.none)
                    TextField("验证码（= 电脑端配对码，4 位）", text: $code)
                        .textFieldStyle(.roundedBorder).keyboardType(.numberPad)
                        .onChange(of: code) { _ in if code.count == 4 { connectRelay() } }
                    Button("连接") { connectRelay() }
                        .buttonStyle(.borderedProminent).frame(maxWidth: .infinity)
                    Text("验证码模式经中继服务器转发，手机与电脑可以不在同一网络。房间号即配对码。")
                        .font(.system(size: 12)).foregroundStyle(VMGray)
                }

                GitHubFooter()
            }
            .padding(22)
        }
        .alert("输入配对码", isPresented: $showPin) {
            TextField("配对码", text: $pin).keyboardType(.numberPad)
            Button("配对并连接") { model.client.submitPin(pin) }
            Button("取消", role: .cancel) {}
        } message: {
            Text("在电脑端托盘/连接面板查看 4 位配对码")
        }
        .onChange(of: pin) { _ in
            if pin.count == 4 { showPin = false; model.client.submitPin(pin) }
        }
        .onChange(of: model.client.state) { st in
            if case .failed(let r) = st, r == "need_pin" { showPin = true }
        }
        .fullScreenCover(isPresented: $showScan) {
            ZStack(alignment: .bottom) {
                QRScanView { s in showScan = false; onScan(s) }
                Button("关闭") { showScan = false }
                    .buttonStyle(.bordered).padding(.bottom, 30)
            }
            .ignoresSafeArea()
        }
    }

    private var statusText: String {
        switch model.client.state {
        case .disconnected: return "未连接"
        case .connecting(let u): return "连接中… \(u)"
        case .connected: return "已连接"
        case .failed(let r):
            switch r {
            case "need_pin": return "需要配对码"
            case "pin_mismatch": return "配对码错误"
            case "unknown_token": return "令牌失效，请重新配对"
            default: return "连接失败：\(r)"
            }
        }
    }

    private func connectLAN() {
        UserDefaults.standard.set(host, forKey: "last_host")
        UserDefaults.standard.set(port, forKey: "last_port")
        model.client.connect(url: "ws://\(host):\(port)/voicemate", pin: nil)
    }

    private func connectRelay() {
        UserDefaults.standard.set(relayHost, forKey: "relay_host")
        model.client.connect(url: "ws://\(relayHost)/room/\(code)?role=phone", pin: code)
    }

    /// 扫码结果：voicemate://host:port/voicemate?pin=xxxx → 自动填地址并（带 PIN 时）直接配对连接。
    private func onScan(_ content: String) {
        let s = content.trimmingCharacters(in: .whitespaces)
        guard s.hasPrefix("voicemate://") else { return }
        var rest = String(s.dropFirst("voicemate://".count))
        var qrPin: String?
        if let q = rest.range(of: "?") {
            qrPin = String(rest[rest.index(after: q.lowerBound)...])
            rest = String(rest[..<q.lowerBound])
        }
        let hostPort = rest.split(separator: "/").first ?? Substring(rest)
        guard let colon = hostPort.lastIndex(of: ":") else { return }
        host = String(hostPort[..<colon])
        port = String(hostPort[hostPort.index(after: colon)...])
        UserDefaults.standard.set(host, forKey: "last_host")
        UserDefaults.standard.set(port, forKey: "last_port")
        let p = qrPin?.hasPrefix("pin=") == true ? String(qrPin!.dropFirst(4)) : nil
        model.client.connect(url: "ws://\(host):\(port)/voicemate", pin: p)
    }
}

// MARK: - 扫码（AVFoundation 二维码识别）

struct QRScanView: UIViewRepresentable {
    let onScan: (String) -> Void
    func makeUIView(context: Context) -> ScanView { ScanView(onScan: onScan) }
    func updateUIView(_ uiView: ScanView, context: Context) {}

    final class ScanView: UIView, AVCaptureMetadataOutputObjectsDelegate {
        private let session = AVCaptureSession()
        private let onScan: (String) -> Void
        private var done = false

        init(onScan: @escaping (String) -> Void) {
            self.onScan = onScan
            super.init(frame: .zero)
            guard let dev = AVCaptureDevice.default(for: .video),
                  let input = try? AVCaptureDeviceInput(device: dev) else { return }
            session.addInput(input)
            let out = AVCaptureMetadataOutput()
            out.setMetadataObjectsDelegate(self, queue: .main)
            session.addOutput(out)
            out.metadataObjectTypes = [.qr]
            let preview = AVCaptureVideoPreviewLayer(session: session)
            preview.frame = bounds
            preview.autoresizingMask = [.flexibleWidth, .flexibleHeight]
            layer.addSublayer(preview)
            AVCaptureDevice.requestAccess(for: .video) { granted in
                if granted { DispatchQueue.main.async { self.session.startRunning() } }
            }
        }
        required init?(coder: NSCoder) { super.init(coder: coder) }

        func metadataOutput(_ output: AVCaptureMetadataOutput,
                            didOutput metadataObjects: [AVMetadataObject],
                            from connection: AVCaptureConnection) {
            guard !done,
                  let o = metadataObjects.first as? AVMetadataMachineReadableCodeObject,
                  let s = o.stringValue else { return }
            done = true
            onScan(s)
            session.stopRunning()
        }
    }
}

// MARK: - 鼠标控制页：镜像 + 触控区 + 三键 + 灵敏度 + 语音输入

struct MouseView: View {
    @ObservedObject var model: AppModel
    @State private var sens: Float = {
        let v = UserDefaults.standard.float(forKey: "sens")
        return v == 0 ? 0.5 : v
    }()
    @State private var text = ""
    @State private var flash = false

    var body: some View {
        ScrollView {
            VStack(spacing: 10) {
                StatusRow(model: model, title: "鼠标控制")
                MirrorBox(cursor: model.client.cursor)
                    .frame(height: 84)
                TouchpadPad(client: model.client)
                    .frame(width: 190, height: 218)
                    .frame(maxWidth: .infinity)
                    .background(
                        LinearGradient(colors: [Color(red: 0.973, green: 0.98, blue: 0.988),
                                                Color(red: 0.91, green: 0.93, blue: 0.953)],
                                       startPoint: .top, endPoint: .bottom),
                        in: Capsule())
                    .overlay(Capsule().strokeBorder(VMBorder, lineWidth: 1.5))
                HStack(spacing: 8) {
                    ForEach([("左键", "left"), ("右键", "right"), ("中键", "middle")], id: \.1) { item in
                        Button(item.0) { model.client.click(item.1) }
                            .buttonStyle(.bordered)
                            .frame(maxWidth: .infinity)
                    }
                }
                HStack {
                    Text("灵敏度").font(.system(size: 12)).foregroundStyle(VMGray)
                    Slider(value: $sens, in: 0...1)
                        .onChange(of: sens) { _ in UserDefaults.standard.set(sens, forKey: "sens") }
                    Text("\(Int(sens * 100))%").font(.system(size: 12)).foregroundStyle(VMGray)
                }
                TextField("🎤 语音转文字… 点按后说话", text: $text)
                    .textFieldStyle(.roundedBorder)
                HStack(spacing: 10) {
                    Button("清空") { model.client.clearInput() }
                        .buttonStyle(.bordered).frame(maxWidth: .infinity)
                    Button(flash ? "✓ 已发送" : (text.isEmpty ? "Enter ↵" : "发 送")) { sendOrEnter() }
                        .buttonStyle(.borderedProminent).frame(maxWidth: .infinity)
                }
                GitHubFooter()
            }
            .padding(.horizontal, 14).padding(.top, 20).padding(.bottom, 10)
        }
    }

    /// 发送键双功能：有文字 = 发送到电脑；空 = 按电脑回车键。
    private func sendOrEnter() {
        let v = text.trimmingCharacters(in: .whitespaces)
        if !v.isEmpty {
            model.client.sendText(v)
            text = ""
            flash = true
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.2) { flash = false }
        } else {
            model.client.sendKey("enter")
        }
    }
}

// MARK: - 电脑屏幕光标镜像

struct MirrorBox: View {
    let cursor: [Int]?

    var body: some View {
        GeometryReader { geo in
            ZStack(alignment: .topLeading) {
                RoundedRectangle(cornerRadius: 10)
                    .fill(Color(red: 0.118, green: 0.161, blue: 0.231))
                Text("电脑屏幕 · 光标镜像")
                    .font(.system(size: 9)).foregroundStyle(VMGray).padding(6)
                if let c = cursor, c[2] > 0, c[3] > 0 {
                    let fx = CGFloat(c[0]) / CGFloat(c[2])
                    let fy = CGFloat(c[1]) / CGFloat(c[3])
                    Circle()
                        .fill(.white)
                        .overlay(Circle().strokeBorder(Color.blue.opacity(0.5), lineWidth: 3))
                        .frame(width: 12, height: 12)
                        .position(x: fx * geo.size.width, y: fy * geo.size.height)
                    Text("(\(Int(fx * 100))%, \(Int(fy * 100))%)")
                        .font(.system(size: 9))
                        .foregroundStyle(Color(red: 0.49, green: 0.83, blue: 0.98))
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                        .padding(6)
                }
            }
        }
    }
}

// MARK: - 鼠标形触控区（手势状态机，与安卓端 MouseScreen 同一套语义）
//   单指滑动 = 相对移动光标；点按 = 左键；快速双击 = 右键；双指点按 = 右键；
//   双指滑动 = 滚轮；按住满 1s（震动）再滑 = 按住左键拖拽选中。

struct TouchpadPad: UIViewRepresentable {
    let client: VoiceMateClient
    func makeUIView(context: Context) -> PadUIView { PadUIView() }
    func updateUIView(_ uiView: PadUIView, context: Context) { uiView.client = client }
}

final class PadUIView: UIView {
    weak var client: VoiceMateClient?

    private var prevPos: [UITouch: CGPoint] = [:]
    private var pointers = 0
    private var maxPointers = 1
    private var moved: CGFloat = 0
    private var dragging = false
    private var longPressed = false
    private var scrollAccum: CGFloat = 0
    private var moveAccumX: CGFloat = 0
    private var moveAccumY: CGFloat = 0
    private var lastTapUpAt = Date.distantPast
    private var pendingLeft: DispatchWorkItem?
    private var watchdog: DispatchWorkItem?
    private var stillMoved: CGFloat = 0
    private var stillTicks = 0
    private let haptic = UIImpactFeedbackGenerator(style: .medium)
    private let slop: CGFloat = 14
    private let doubleTapSec: TimeInterval = 0.26

    // 相对移动增益：屏幕(宽/高)/触控区(宽/高) × (0.5+灵敏度)
    private func scales() -> (CGFloat, CGFloat) {
        let raw = UserDefaults.standard.float(forKey: "sens")
        let sens = raw == 0 ? 0.5 : CGFloat(raw)
        let f = 0.5 + sens
        guard let c = client?.cursor, c.count == 4, c[2] > 0, c[3] > 0,
              bounds.width > 0, bounds.height > 0 else { return (4, 4) }
        return (CGFloat(c[2]) / bounds.width * f, CGFloat(c[3]) / bounds.height * f)
    }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
        pointers += touches.count
        maxPointers = max(maxPointers, pointers)
        for t in touches { prevPos[t] = t.location(in: self) }
        if pointers == 1 {
            moved = 0; dragging = false; longPressed = false
            scrollAccum = 0; moveAccumX = 0; moveAccumY = 0
            maxPointers = 1
            stillTicks = 0; stillMoved = moved
            tickWatchdog()
        }
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent) {
        var dxSum: CGFloat = 0
        var dySum: CGFloat = 0
        var n = 0
        for t in touches {
            let p = t.location(in: self)
            if let prev = prevPos[t] {
                let dx = p.x - prev.x
                let dy = p.y - prev.y
                moved += abs(dx) + abs(dy)
                dxSum += dx; dySum += dy; n += 1
            }
            prevPos[t] = p
        }
        if pointers == 1 && moved > slop {
            // 单指滑动：相对移动；长按就绪后再滑 = 按下左键进入拖拽
            let (sx, sy) = scales()
            if longPressed && !dragging {
                client?.clickAction("left", "down")
                dragging = true
            }
            moveAccumX += dxSum * sx
            moveAccumY += dySum * sy
            if abs(moveAccumX) >= 8 || abs(moveAccumY) >= 8 {
                client?.sendMouseRel(clamp(Int(moveAccumX)), clamp(Int(moveAccumY)))
                moveAccumX = 0; moveAccumY = 0
            }
        } else if pointers >= 2 && moved > slop {
            // 双指滑动：滚轮（自然方向，与手指移动同号）
            watchdog?.cancel(); watchdog = nil
            if n > 0 {
                scrollAccum += dySum / CGFloat(n)
                if abs(scrollAccum) >= 20 {
                    client?.scroll(clamp(Int(scrollAccum * 4)))
                    scrollAccum = 0
                }
            }
        }
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent) { finish(touches) }
    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent) { finish(touches) }

    private func finish(_ touches: Set<UITouch>) {
        for t in touches { prevPos[t] = nil }
        pointers = max(0, pointers - touches.count)
        guard pointers == 0 else { return }
        watchdog?.cancel(); watchdog = nil
        if dragging {
            client?.clickAction("left", "up")
            dragging = false
            return
        }
        guard moved <= slop, !longPressed else { return }
        // 点按族：单指=左键（去抖等待双击）；快速双击/双指=右键
        let now = Date()
        if maxPointers >= 2 {
            pendingLeft?.cancel(); pendingLeft = nil; lastTapUpAt = .distantPast
            client?.click("right")
        } else if now.timeIntervalSince(lastTapUpAt) < doubleTapSec, pendingLeft != nil {
            pendingLeft?.cancel(); pendingLeft = nil; lastTapUpAt = .distantPast
            client?.click("right")
        } else {
            lastTapUpAt = now
            let item = DispatchWorkItem { [weak self] in self?.client?.click("left") }
            pendingLeft = item
            DispatchQueue.main.asyncAfter(deadline: .now() + doubleTapSec, execute: item)
        }
    }

    /// 看门狗：按住不动满 1s → 拖拽就绪 + 震动提示；移动中不触发。
    private func tickWatchdog() {
        if moved == stillMoved { stillTicks += 1 } else { stillTicks = 0; stillMoved = moved }
        if stillTicks >= 10 && !longPressed {
            longPressed = true
            haptic.impactOccurred()
        }
        let next = DispatchWorkItem { [weak self] in self?.tickWatchdog() }
        watchdog = next
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.1, execute: next)
    }

    private func clamp(_ v: Int) -> Int { min(max(v, -200), 200) }
}

// MARK: - 程序控制页：窗口卡片列表（再按=最小化）+ 语音输入

struct ProgramView: View {
    @ObservedObject var model: AppModel
    @State private var text = ""
    @State private var flash = false

    private var avatarPalette: [Color] {
        [Color(red: 0.231, green: 0.51, blue: 0.965), Color(red: 0.545, green: 0.361, blue: 0.965),
         Color(red: 0.925, green: 0.282, blue: 0.6), Color(red: 0.976, green: 0.451, blue: 0.086),
         Color(red: 0.063, green: 0.725, blue: 0.506), Color(red: 0.024, green: 0.714, blue: 0.835),
         Color(red: 0.961, green: 0.62, blue: 0.043), Color(red: 0.392, green: 0.455, blue: 0.545)]
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                StatusRow(model: model, title: statusTitle)

                sectionHeader("电脑窗口" + (model.client.windows.isEmpty ? "" : " · \(model.client.windows.count)")) {
                    Button("↻ 刷新") { model.client.listWindows() }
                        .font(.system(size: 12)).foregroundStyle(VMIndigo)
                }
                .padding(.top, 16)

                if model.client.windows.isEmpty {
                    Text("点右上「↻ 刷新」列出电脑打开的窗口\n点窗口 = 切换并聚焦输入框；再按一次 = 最小化")
                        .font(.system(size: 11)).foregroundStyle(VMGray)
                        .frame(maxWidth: .infinity)
                        .padding(14)
                        .background(Color(red: 0.973, green: 0.98, blue: 0.988), in: RoundedRectangle(cornerRadius: 12))
                } else {
                    VStack(spacing: 8) {
                        ForEach(model.client.windows) { w in
                            WindowCard(w: w, active: w.hwnd == model.client.foregroundHwnd,
                                       palette: avatarPalette) {
                                pick(w)
                            }
                        }
                    }
                }

                sectionHeader("语音输入") { EmptyView() }.padding(.top, 18)
                TextField("点按此处输入… 用系统键盘的 🎤 说话", text: $text, axis: .vertical)
                    .textFieldStyle(.roundedBorder).lineLimit(3...5)
                HStack(spacing: 10) {
                    Button("清空") { model.client.clearInput() }
                        .buttonStyle(.bordered).frame(maxWidth: .infinity)
                    Button(flash ? "✓ 已发送" : (text.isEmpty ? "Enter ↵" : "发 送")) { sendOrEnter() }
                        .buttonStyle(.borderedProminent).frame(maxWidth: .infinity)
                }
                .padding(.top, 10)
                Text("💡 文字将出现在电脑当前光标处；兼容任意输入法的 🎤。")
                    .font(.system(size: 11))
                    .foregroundStyle(Color(red: 0.573, green: 0.251, blue: 0.055))
                    .padding(.horizontal, 8).padding(.vertical, 6)
                    .background(Color(red: 1, green: 0.984, blue: 0.918), in: RoundedRectangle(cornerRadius: 8))
                    .padding(.top, 8)

                GitHubFooter().padding(.top, 12)
            }
            .padding(.horizontal, 16).padding(.top, 16).padding(.bottom, 16)
        }
        .onAppear { model.client.listWindows() }
    }

    private var statusTitle: String {
        if case .connected(let pc, let relay) = model.client.state {
            return "\(pc)\(relay ? "（中继）" : "（局域网）")"
        }
        return ""
    }

    /// 第一下 = 激活并聚焦输入框；再按当前前台窗口 = 最小化；随后刷新列表。
    private func pick(_ w: WinItem) {
        if w.hwnd == model.client.foregroundHwnd { model.client.minimizeWin(w.hwnd) }
        else { model.client.activateWin(w.hwnd) }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { model.client.listWindows() }
    }

    private func sendOrEnter() {
        let v = text.trimmingCharacters(in: .whitespaces)
        if !v.isEmpty {
            model.client.sendText(v)
            text = ""
            flash = true
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.2) { flash = false }
        } else {
            model.client.sendKey("enter")
        }
    }

    @ViewBuilder
    private func sectionHeader(_ title: String, @ViewBuilder trailing: () -> some View) -> some View {
        HStack {
            Rectangle().fill(VMIndigo).frame(width: 3, height: 14)
            Text(title).font(.system(size: 14, weight: .semibold)).foregroundStyle(Color(red: 0.2, green: 0.25, blue: 0.33))
            Spacer()
            trailing()
        }
    }
}

struct WindowCard: View {
    let w: WinItem
    let active: Bool
    let palette: [Color]
    let onPick: () -> Void

    var body: some View {
        Button(action: onPick) {
            HStack(spacing: 10) {
                ZStack {
                    RoundedRectangle(cornerRadius: 10).fill(avatarColor)
                    Text(letter).foregroundStyle(.white).font(.system(size: 16, weight: .bold))
                }
                .frame(width: 38, height: 38)
                VStack(alignment: .leading, spacing: 2) {
                    Text(w.title.isEmpty ? w.proc : w.title)
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(Color(red: 0.118, green: 0.161, blue: 0.231))
                        .lineLimit(1)
                    HStack(spacing: 6) {
                        Text(w.proc.isEmpty ? "窗口" : w.proc)
                            .font(.system(size: 10)).foregroundStyle(VMGray).lineLimit(1)
                        if active {
                            Text("当前")
                                .font(.system(size: 9)).foregroundStyle(VMGreen)
                                .padding(.horizontal, 5).padding(.vertical, 1)
                                .background(Color(red: 0.82, green: 0.98, blue: 0.92), in: RoundedRectangle(cornerRadius: 4))
                        }
                    }
                }
                Spacer()
                Text(active ? "—" : "›").font(.system(size: active ? 16 : 20)).foregroundStyle(Color(red: 0.796, green: 0.835, blue: 0.882))
            }
            .padding(.horizontal, 12).padding(.vertical, 10)
            .background(active ? Color(red: 0.941, green: 0.992, blue: 0.965) : .white, in: RoundedRectangle(cornerRadius: 12))
            .overlay(
                RoundedRectangle(cornerRadius: 12)
                    .stroke(active ? Color(red: 0.525, green: 0.937, blue: 0.682) : VMBorder, lineWidth: active ? 1.5 : 1)
            )
            .shadow(color: .black.opacity(0.06), radius: 2, y: 1)
        }
        .buttonStyle(.plain)
    }

    private var avatarColor: Color {
        palette[abs(w.proc.hashValue) % palette.count]
    }
    private var letter: String {
        let src = w.proc.isEmpty ? w.title : w.proc
        return String(src.trimmingCharacters(in: .whitespaces).first ?? "?").uppercased()
    }
}