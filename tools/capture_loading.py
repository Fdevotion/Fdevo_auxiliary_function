"""在真机客户端里连拍启动画面（GDI BitBlt），用来验证加载界面到底画了什么。

用法:
    python tools/capture_loading.py --out tools/load2 --frames 24 --interval 0.25

窗口标题以 "Minecraft" 开头（SDL_app）。PrintWindow 在这个窗口上拿不到内容，
所以走 GetWindowDC + BitBlt，再把 BGRX 位图交给 Pillow 存图。
"""

import argparse
import ctypes
import ctypes.wintypes as wt
import os
import time

from PIL import Image

user32 = ctypes.windll.user32
gdi32 = ctypes.windll.gdi32

SRCCOPY = 0x00CC0020
DIB_RGB_COLORS = 0


class BITMAPINFOHEADER(ctypes.Structure):
    _fields_ = [
        ("biSize", wt.DWORD), ("biWidth", wt.LONG), ("biHeight", wt.LONG),
        ("biPlanes", wt.WORD), ("biBitCount", wt.WORD), ("biCompression", wt.DWORD),
        ("biSizeImage", wt.DWORD), ("biXPelsPerMeter", wt.LONG), ("biYPelsPerMeter", wt.LONG),
        ("biClrUsed", wt.DWORD), ("biClrImportant", wt.DWORD),
    ]


class BITMAPINFO(ctypes.Structure):
    _fields_ = [("bmiHeader", BITMAPINFOHEADER), ("bmiColors", wt.DWORD * 3)]


def find_window():
    result = []

    @ctypes.WINFUNCTYPE(wt.BOOL, wt.HWND, wt.LPARAM)
    def enum_proc(hwnd, _):
        length = user32.GetWindowTextLengthW(hwnd)
        if length > 0:
            buf = ctypes.create_unicode_buffer(length + 1)
            user32.GetWindowTextW(hwnd, buf, length + 1)
            if buf.value.startswith("Minecraft*") or buf.value.startswith("Minecraft 26"):
                result.append((hwnd, buf.value))
        return True

    user32.EnumWindows(enum_proc, 0)
    return result[0] if result else None


def grab(hwnd, w, h):
    hdc = user32.GetWindowDC(hwnd)
    mem = gdi32.CreateCompatibleDC(hdc)
    bmp = gdi32.CreateCompatibleBitmap(hdc, w, h)
    gdi32.SelectObject(mem, bmp)
    gdi32.BitBlt(mem, 0, 0, w, h, hdc, 0, 0, SRCCOPY)

    info = BITMAPINFO()
    info.bmiHeader.biSize = ctypes.sizeof(BITMAPINFOHEADER)
    info.bmiHeader.biWidth = w
    info.bmiHeader.biHeight = -h
    info.bmiHeader.biPlanes = 1
    info.bmiHeader.biBitCount = 32
    info.bmiHeader.biCompression = 0

    buf = ctypes.create_string_buffer(w * h * 4)
    gdi32.GetDIBits(mem, bmp, 0, h, buf, ctypes.byref(info), DIB_RGB_COLORS)
    gdi32.DeleteObject(bmp)
    gdi32.DeleteDC(mem)
    user32.ReleaseDC(hwnd, hdc)
    return Image.frombuffer("RGB", (w, h), buf, "raw", "BGRX", 0, 1)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="tools/load2")
    ap.add_argument("--frames", type=int, default=24)
    ap.add_argument("--interval", type=float, default=0.25)
    args = ap.parse_args()

    os.makedirs(args.out, exist_ok=True)
    deadline = time.time() + 180
    found = None
    while time.time() < deadline:
        found = find_window()
        if found:
            break
        time.sleep(0.5)
    if not found:
        print("没有找到 Minecraft 窗口")
        return 1

    hwnd, title = found
    rect = wt.RECT()
    user32.GetClientRect(hwnd, ctypes.byref(rect))
    w, h = rect.right, rect.bottom
    print("窗口:", title, w, "x", h)

    # 前几帧最值钱（加载界面），密集抓一段
    for i in range(args.frames):
        try:
            img = grab(hwnd, w, h)
            img.save(os.path.join(args.out, "frame_%02d.png" % i))
        except Exception as exc:  # 窗口消失/尺寸变化都忽略
            print("第 %d 帧失败: %s" % (i, exc))
        time.sleep(args.interval)
    print("抓完", args.frames, "帧 ->", args.out)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
