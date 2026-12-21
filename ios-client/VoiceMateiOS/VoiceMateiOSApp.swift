import Combine
import Foundation
import SwiftUI

// MARK: - 协议消息（与仓库根 PROTOCOL.md 一一对应）

enum VMProtocol {
    static func json(_ dict: [String: Any]) -> String {
        guard let data = try? JSONSerialization.data(withJSONObject: dict),
              let s = String(data: data, encoding: .utf8) else { return "{}" }
        return s
    }
    static func auth(pin: String?, token: String?) -> String {
        var d: [String: Any] = ["t": "auth"]
        if let pin { d["pin"] = pin }
        if let token { d["token"] = token }
        return json(d)
    }
    static func text(_ content: String) -> String { json(["t": "text", "content": content]) }
    static func key(_ k: String) -> String { json(["t": "key", "key": k]) }
    static func mouseRel(_ dx: Int, _ dy: Int) -> String { json(["t": "mouse_rel", "dx": dx, "dy": dy]) }
    static func click(_ btn: String, _ action: String) -> String { json(["t": "click", "btn": btn, "action": action]) }
    /// 锁定按键心跳：只续约电脑端防卡键计时，不注入输入。
    static func clickHold(_ btn: String) -> String { json(["t": "click_hold", "btn": btn]) }
    static func scroll(_ dy: Int) -> String { json(["t": "scroll", "dy": dy]) }
    static func clear() -> String { json(["t": "clear"]) }
    static func listWindows() -> String { json(["t": "list_windows"]) }
    static func activateWin(_ hwnd: Int64) -> String { json(["t": "activate_win", "hwnd": hwnd]) }
    static func minimizeWin(_ hwnd: Int64) -> String { json(["t": "minimize_win", "hwnd": hwnd]) }
    /// 关闭指定窗口（卡片左滑露出红色关闭标记后点击；电脑端 WM_CLOSE 礼貌关闭）。
    static func closeWin(_ hwnd: Int64) -> String { json(["t": "close_win", "hwnd": hwnd]) }
}

/// 电脑端活动窗口列表项。
struct WinItem: Identifiable, Equatable {
    let hwnd: Int64
    let title: String
    let proc: String
    var id: Int64 { hwnd }
}

enum ConnState: Equatable {
    case disconnected
    case connecting(String)
    case connected(pcName: String, viaRelay: Bool)
    /// "need_pin" 表示没有可用令牌，UI 应弹出配对码输入。
    case failed(String)
}

// MARK: - WebSocket 客户端（局域网或中继；断线指数退避自动重连）

final class VoiceMateClient: NSObject, ObservableObject, URLSessionWebSocketDelegate {
    @Published var state: ConnState = .disconnected
    /// 电脑端真实光标 [x, y, screenW, screenH]：镜像显示 + 相对移动增益换算。
    @Published var cursor: [Int]? = nil
    @Published var windows: [WinItem] = []
    /// 电脑端当前前台窗口 hwnd：卡片"当前"高亮 + 再按=最小化判定。
    @Published var foregroundHwnd: Int64 = 0
    /// 锁定（点亮）中的鼠标键："left"/"middle"/"right"，nil = 无。切换菜单不丢失。
    @Published var heldButton: String? = nil
    private var holdTimer: Timer?

    private let session: URLSession
    private var task: URLSessionWebSocketTask?
    private var pendingTask: URLSessionWebSocketTask?
    private let defaults = UserDefaults.standard
    private var lastURL: String = ""
    private var reconnectGen = 0
    private var reconnectAttempts = 0
    private var intentional = false

    override init() {
        session = URLSession(configuration: .default, delegate: nil, delegateQueue: nil)
        super.init()
        session.delegate = self
    }

    func connect(url: String, pin: String?) {
        lastURL = url
        reconnectGen += 1
        reconnectAttempts = 0
        intentional = false
        task?.cancel(with: .normalClosure, reason: nil)
        guard let parsed = URL(string: url) else { state = .failed("bad_url"); return }
        state = .connecting(url)
        let t = session.webSocketTask(with: parsed)
        task = t
        t.resume()
        if let pin {
            t.send(.string(VMProtocol.auth(pin: pin, token: nil))) { _ in }
        } else if let tok = defaults.string(forKey: "token_\(url)") {
            t.send(.string(VMProtocol.auth(pin: nil, token: tok))) { _ in }
        } else {
            pendingTask = t
            state = .failed("need_pin")
        }
        receiveLoop(t)
    }

    private func receiveLoop(_ t: URLSessionWebSocketTask) {
        Task { [weak self] in
            guard let self else { return }
            while !Task.isCancelled {
                do {
                    let msg = try await t.receive()
                    switch msg {
                    case .string(let s): self.handle(s)
                    case .data(let d): if let s = String(data: d, encoding: .utf8) { self.handle(s) }
                    @unknown default: break
                    }
                } catch {
                    if t === self.task { self.noteFailure(error) }
                    return
                }
            }
        }
    }

    private func handle(_ raw: String) {
        guard let data = raw.data(using: .utf8),
              let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
              let t = obj["t"] as? String else { return }
        switch t {
        case "auth_ok":
            pendingTask = nil
            if let tok = obj["token"] as? String, !tok.isEmpty {
                defaults.set(tok, forKey: "token_\(lastURL)")
            }
            state = .connected(pcName: obj["pcName"] as? String ?? "", viaRelay: lastURL.contains("/room/"))
        case "auth_fail":
            let reason = obj["reason"] as? String ?? "auth_fail"
            if reason == "unknown_token" { defaults.removeObject(forKey: "token_\(lastURL)") }
            pendingTask = task
            state = .failed(reason)
        case "cursor":
            cursor = [
                obj["x"] as? Int ?? 0, obj["y"] as? Int ?? 0,
                obj["screenW"] as? Int ?? 0, obj["screenH"] as? Int ?? 0,
            ]
        case "windows":
            var list: [WinItem] = []
            if let arr = obj["items"] as? [[String: Any]] {
                for o in arr {
                    list.append(WinItem(
                        hwnd: o["hwnd"] as? Int64 ?? 0,
                        title: o["title"] as? String ?? "",
                        proc: o["proc"] as? String ?? "",
                    ))
                }
            }
            windows = list
            foregroundHwnd = obj["fg"] as? Int64 ?? 0
        default:
            break
        }
    }

    private func noteFailure(_ err: Error) {
        guard !intentional else { return }
        pendingTask = nil
        state = .failed((err as? URLError)?.localizedDescription ?? err.localizedDescription)
        scheduleReconnect()
    }

    /// 断线/失败后按指数退避自动重连（1s→2s→…→30s 封顶），与 PROTOCOL §2.3 一致。
    private func scheduleReconnect() {
        guard !intentional, !lastURL.isEmpty else { return }
        reconnectGen += 1
        let gen = reconnectGen
        let delayMs = min(30_000, 1000 << min(reconnectAttempts, 5))
        reconnectAttempts += 1
        DispatchQueue.main.asyncAfter(deadline: .now() + Double(delayMs) / 1000.0) { [weak self] in
            guard let self, gen == self.reconnectGen else { return }
            if case .connected = self.state { return }
            self.state = .connecting(self.lastURL)
            self.connect(url: self.lastURL, pin: nil)
        }
    }

    /// 在 need_pin 保持的连接上补交配对码。
    func submitPin(_ pin: String) {
        guard let t = pendingTask else { return }
        pendingTask = nil
        t.send(.string(VMProtocol.auth(pin: pin, token: nil))) { _ in }
    }

    private func send(_ s: String) { task?.send(.string(s)) { _ in } }
    func sendText(_ c: String) { send(VMProtocol.text(c)) }
    func sendKey(_ k: String) { send(VMProtocol.key(k)) }
    func clearInput() { send(VMProtocol.clear()) }
    func listWindows() { send(VMProtocol.listWindows()) }
    func activateWin(_ h: Int64) { send(VMProtocol.activateWin(h)) }
    func minimizeWin(_ h: Int64) { send(VMProtocol.minimizeWin(h)) }
    func closeWin(_ h: Int64) { send(VMProtocol.closeWin(h)) }
    func sendMouseRel(_ dx: Int, _ dy: Int) { send(VMProtocol.mouseRel(dx, dy)) }
    func click(_ btn: String) { send(VMProtocol.click(btn, "down")); send(VMProtocol.click(btn, "up")) }
    func clickAction(_ btn: String, _ action: String) { send(VMProtocol.click(btn, action)) }
    func scroll(_ dy: Int) { send(VMProtocol.scroll(dy)) }

    /// 三键锁定：点一下 = 按下并点亮（每 2s 发 click_hold 心跳，防电脑端 5s 防卡键误释放）；
    /// 再点同一键 = 抬起熄灭；点亮期间触控板滑动 = 拖拽(左)/滚动(中)/框选(右)。
    func toggleLatch(_ btn: String) {
        let cur = heldButton
        if cur == btn {
            clickAction(btn, "up")
            heldButton = nil
            stopHoldHeartbeat()
        } else {
            if let cur { clickAction(cur, "up") }
            clickAction(btn, "down")
            heldButton = btn
            startHoldHeartbeat(btn)
        }
    }

    private func startHoldHeartbeat(_ btn: String) {
        stopHoldHeartbeat()
        holdTimer = Timer.scheduledTimer(withTimeInterval: 2, repeats: true) { [weak self] _ in
            self?.send(VMProtocol.clickHold(btn))
        }
    }

    private func stopHoldHeartbeat() {
        holdTimer?.invalidate()
        holdTimer = nil
    }

    /// 断开/断线时熄灭锁定态（电脑端会在会话心跳里自动补 up）。
    private func clearHeld() {
        stopHoldHeartbeat()
        heldButton = nil
    }

    func disconnect() {
        intentional = true
        task?.cancel(with: .normalClosure, reason: nil)
        task = nil
        clearHeld()
        state = .disconnected
    }

    func urlSession(_ session: URLSession, webSocketTask: URLSessionWebSocketTask,
                    didOpenWithProtocol protocol: URLProtectionSpace?) {}

    func urlSession(_ session: URLSession, webSocketTask: URLSessionWebSocketTask,
                    didCloseWith closeCode: URLSessionWebSocketTask.CloseCode, reason: Data?) {
        guard webSocketTask === task else { return }
        pendingTask = nil
        clearHeld()
        state = .disconnected
        scheduleReconnect()
    }
}

/// 应用级状态：连接客户端 + 当前底部菜单（0 = 鼠标控制，1 = 程序控制）。
final class AppModel: ObservableObject {
    let client = VoiceMateClient()
    @Published var tab = 0
    /// 程序控制页选中的窗口 hwnd（0 = 无选中；切换菜单不丢失，断线时清除）。
    @Published var selectedHwnd: Int64 = 0
    private var cancellables = Set<AnyCancellable>()

    init() {
        // 客户端任何 @Published 变化（连接态/光标/锁定键/窗口列表）转发给 AppModel，
        // 视图只观察 AppModel 即可全量刷新。
        client.objectWillChange
            .sink { [weak self] _ in self?.objectWillChange.send() }
            .store(in: &cancellables)
    }
}

@main
struct VoiceMateiOSApp: App {
    var body: some Scene {
        WindowGroup { ContentView() }
    }
}