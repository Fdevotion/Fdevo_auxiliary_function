"""把一段 mp4 抽成启动动画帧（内置视频素材）。

用法:
    python tools/extract_video.py "C:\\path\\to\\video.mp4"

默认取原片第 1.0 秒开始、6 秒长度、10fps、512x288，输出到
src/main/resources/assets/fdevo_aux/splash/video/frame_000.jpg … 并重写 manifest.json。

为什么离线抽帧：模组运行时不带视频解码库（Java 侧只有 ImageIO），
所以视频必须在打包前转成逐帧 jpg，加载界面只负责按帧率翻图。
"""

import json
import os
import subprocess
import sys

START = 0.5          # 从第几秒开始截
DURATION = 17.0      # 截多长：原片几乎全片（雪山→湖→灯塔→日落→秋林→沼泽→雨林），8fps 采样 136 帧，
SAMPLE_FPS = 8       # 播放按 24fps 走完只要 5.7 秒 → 3 倍快放，加载界面里能看到好几段不同的景色
PLAY_FPS = 24        # 加载界面里的播放帧率（写进 manifest，模组按它算该显示第几帧）
WIDTH = 1280         # 输出宽度（加载窗口只有 854x480，720p 已够清晰，解码也快一倍）
HEIGHT = 720
QUALITY = "4"        # ffmpeg 的 jpg 质量（数字越小越清晰、体积越大；720p 取 4 也很清晰）

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_DIR = os.path.join(ROOT, "src", "main", "resources", "assets", "fdevo_aux", "splash", "video")


def find_ffmpeg() -> str:
    """优先用 tools/pydeps 里 imageio-ffmpeg 自带的 ffmpeg，其次找 PATH 上的 ffmpeg。"""
    sys.path.insert(0, os.path.join(ROOT, "tools", "pydeps"))
    try:
        import imageio_ffmpeg  # type: ignore
        return imageio_ffmpeg.get_ffmpeg_exe()
    except Exception:
        return "ffmpeg"


def main() -> int:
    if len(sys.argv) < 2:
        print(__doc__)
        return 2
    source = sys.argv[1]
    if not os.path.isfile(source):
        print("找不到视频文件:", source)
        return 1

    os.makedirs(OUT_DIR, exist_ok=True)
    for name in os.listdir(OUT_DIR):
        if name.startswith("frame_") and name.endswith(".jpg"):
            os.remove(os.path.join(OUT_DIR, name))

    pattern = os.path.join(OUT_DIR, "frame_%03d.jpg")
    cmd = [
        find_ffmpeg(), "-hide_banner", "-loglevel", "error", "-y",
        "-ss", str(START), "-t", str(DURATION), "-i", source,
        "-vf", "fps=%d,scale=%d:%d:flags=lanczos" % (SAMPLE_FPS, WIDTH, HEIGHT),
        "-q:v", QUALITY, pattern,
    ]
    print("running:", " ".join(cmd))
    subprocess.run(cmd, check=True)

    frames = sorted(n for n in os.listdir(OUT_DIR) if n.startswith("frame_") and n.endswith(".jpg"))

    # ffmpeg 从 1 开始编号，而 Java 侧按 frame_000.jpg 起步读，这里统一改成 0 基
    for offset, name in enumerate(frames):
        target = "frame_%03d.jpg" % offset
        if name != target:
            os.rename(os.path.join(OUT_DIR, name), os.path.join(OUT_DIR, target))
    frames = sorted(n for n in os.listdir(OUT_DIR) if n.startswith("frame_") and n.endswith(".jpg"))
    manifest = {
        "fps": PLAY_FPS,
        "frames": len(frames),
        "width": WIDTH,
        "height": HEIGHT,
        "note": "内置启动动画：原片第 %.1f~%.1f 秒（%.1f 倍快放），按 %dfps 播放 / %dx%d，共 %d 张 jpg，加载界面里循环播放。"
                % (START, START + DURATION, PLAY_FPS / SAMPLE_FPS, PLAY_FPS, WIDTH, HEIGHT, len(frames)),
    }
    with open(os.path.join(OUT_DIR, "manifest.json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(manifest, f, ensure_ascii=False, indent=2)
        f.write("\n")

    total = sum(os.path.getsize(os.path.join(OUT_DIR, n)) for n in frames)
    print("frames = %d, total = %.2f MB, manifest 已更新" % (len(frames), total / 1024 / 1024))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
