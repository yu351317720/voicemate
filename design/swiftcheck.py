r"""iOS Swift 文件结构自检：括号配平 + 关键符号出现次数（无 Xcode 环境下的替代校验）。

需正确处理 Swift 字符串插值 \(...) 以及插值内部嵌套的字符串字面量。
用法：python design/swiftcheck.py <file.swift> [<baseline.swift>]
"""
import pathlib
import sys


def balance(src: str):
    bal = {"(": 0, "[": 0, "{": 0}
    pairs = {")": "(", "]": "[", "}": "{"}
    # 栈：("str", None) 普通字符串 / ("interp", depth) 插值上下文
    stack = []
    i, n = 0, len(src)
    while i < n:
        ch = src[i]
        top = stack[-1] if stack else None
        if top and top[0] == "interp":
            if ch == '"':
                stack.append(["str", 0])      # 插值里的嵌套字符串
            elif ch == "(":
                bal["("] += 1
                top[1] += 1
            elif ch == ")":
                bal["("] -= 1
                top[1] -= 1
                if top[1] == 0:
                    stack.pop()
            elif ch in "[{":
                bal[ch] += 1
            elif ch in "]}":
                bal[pairs[ch]] -= 1
            i += 1
            continue
        if top and top[0] == "str":
            if ch == "\\" and i + 1 < n:
                if src[i + 1] == "(":
                    bal["("] += 1
                    stack.append(["interp", 1])
                    i += 2
                    continue
                i += 2
                continue
            if ch == '"':
                stack.pop()
            i += 1
            continue
        # 代码区
        if ch == "/" and i + 1 < n and src[i + 1] == "/":
            while i < n and src[i] != "\n":
                i += 1
            continue
        if ch == '"':
            stack.append(["str", 0])
            i += 1
            continue
        if ch in bal:
            bal[ch] += 1
        elif ch in pairs:
            bal[pairs[ch]] -= 1
        i += 1
    return bal


def main():
    target = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "ios-client/VoiceMateiOS/ContentView.swift")
    src = target.read_text(encoding="utf-8")
    bal = balance(src)
    ok = all(v == 0 for v in bal.values())
    print(f"{target.name}: 括号配平 {bal} -> {'OK' if ok else '不平衡!'}")
    if len(sys.argv) > 2:
        base = pathlib.Path(sys.argv[2])
        b2 = balance(base.read_text(encoding="utf-8"))
        same = b2 == bal
        print(f"  基线 {base.name}: {b2} -> {'与基线一致（无新增失衡）' if same else '与基线不同，需复查'}")
    for name in ["onSinglePick", "SwipeCloseCard", "UnevenRoundedRectangle", "doublePick", "pick("]:
        print(f"  {name}: {src.count(name)} 处")
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
