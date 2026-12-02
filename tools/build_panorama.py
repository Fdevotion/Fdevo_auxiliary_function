"""把 CozyUI 的立方体贴图 (panorama_0..5) 拼成一条 360 度的柱面全景条。

输出：azimuth 0..360 映射到 x，elevation +VFOV/2..-VFOV/2 映射到 y。
用法：python build_panorama.py <输入目录> <输出 png> [宽] [高] [垂直视角角度]
"""
import sys
import math
import numpy as np
from PIL import Image

FACES = ["panorama_%d.png" % i for i in range(6)]


def load_faces(src_dir):
    faces = []
    for name in FACES:
        img = Image.open("%s/%s" % (src_dir, name)).convert("RGB")
        faces.append(np.asarray(img, dtype=np.float32))
    return faces


def sample(faces, W, H, vfov_deg):
    """标准 GL 立方体贴图约定：0=+X 1=-X 2=+Y 3=-Y 4=+Z 5=-Z。"""
    u = (np.arange(W, dtype=np.float32) + 0.5) / W
    v = (np.arange(H, dtype=np.float32) + 0.5) / H
    theta = u * (2.0 * math.pi)                      # 从 +Z 转向 +X
    vfov = math.radians(vfov_deg)
    phi = (0.5 - v) * vfov                           # 上正下负
    ct, st = np.cos(theta)[None, :], np.sin(theta)[None, :]
    cp, sp = np.cos(phi)[:, None], np.sin(phi)[:, None]
    x = st * cp
    y = np.broadcast_to(sp, (H, W))
    z = ct * cp

    ax, ay, az = np.abs(x), np.abs(y), np.abs(z)
    out = np.zeros((H, W, 3), dtype=np.float32)

    def put(mask, face_idx, s, t):
        f = faces[face_idx]
        fh, fw = f.shape[0], f.shape[1]
        px = np.clip(((s + 1.0) * 0.5 * (fw - 1)), 0, fw - 1)
        py = np.clip(((t + 1.0) * 0.5 * (fh - 1)), 0, fh - 1)
        x0 = np.floor(px).astype(np.int32)
        y0 = np.floor(py).astype(np.int32)
        x1 = np.minimum(x0 + 1, fw - 1)
        y1 = np.minimum(y0 + 1, fh - 1)
        fx = (px - x0)[..., None]
        fy = (py - y0)[..., None]
        c00 = f[y0, x0]
        c10 = f[y0, x1]
        c01 = f[y1, x0]
        c11 = f[y1, x1]
        top = c00 * (1 - fx) + c10 * fx
        bot = c01 * (1 - fx) + c11 * fx
        out[mask] = (top * (1 - fy) + bot * fy)[mask]

    mx = (ax >= ay) & (ax >= az)
    my = (ay > ax) & (ay >= az)
    mz = (az > ax) & (az > ay)

    put(mx & (x > 0), 0, -z / ax, -y / ax)
    put(mx & (x < 0), 1, z / ax, -y / ax)
    put(mz & (z > 0), 4, x / az, -y / az)
    put(mz & (z < 0), 5, -x / az, -y / az)
    put(my & (y > 0), 2, x / ay, z / ay)
    put(my & (y < 0), 3, x / ay, -z / ay)
    return Image.fromarray(np.clip(out, 0, 255).astype(np.uint8), "RGB")


def main():
    src = sys.argv[1]
    dst = sys.argv[2]
    W = int(sys.argv[3]) if len(sys.argv) > 3 else 4096
    H = int(sys.argv[4]) if len(sys.argv) > 4 else 512
    vfov = float(sys.argv[5]) if len(sys.argv) > 5 else 45.0
    faces = load_faces(src)
    img = sample(faces, W, H, vfov)
    img.save(dst, optimize=True)
    print("wrote %s  %dx%d  vfov=%.1f" % (dst, img.width, img.height, vfov))


if __name__ == "__main__":
    main()
