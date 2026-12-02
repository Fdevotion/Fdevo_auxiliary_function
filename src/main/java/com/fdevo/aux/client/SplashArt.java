package com.fdevo.aux.client;

import com.fdevo.aux.FdevoAux;
import com.fdevo.aux.config.FdevoConfig;
import com.fdevo.aux.config.SplashCatalog;
import com.fdevo.aux.fsa.Fsa;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Stream;

/**
 * 自定义启动画面：把一个图片文件、一张 gif 动图，或者一个装着编号图片的目录（当成逐帧视频播放），
 * 画到原版启动加载界面上。
 *
 * <p>帧数上限 {@value #MAX_FRAMES}：gif 超过这个帧数会**均匀抽帧**（不是只放前 30 帧），
 * 单边像素上限按帧数动态收紧（帧越多单帧越小），这样几十帧也不会把显存和内存吃满。</p>
 */
public final class SplashArt {

    /** 允许的最大帧数（gif 超过就抽帧）。 */
    public static final int MAX_FRAMES = 30;

    private static final List<Identifier> FRAME_IDS = new ArrayList<>();
    private static final List<DynamicTexture> FRAME_TEXTURES = new ArrayList<>();

    private static String loadedPath = "";
    private static int width;
    private static int height;
    private static int frameIndex;
    private static long lastFrameAt;
    private static boolean failed;

    /** 全景模式开始时刻（0 表示还没开始转）；转一圈 {@value #PANORAMA_TURN_SECONDS} 秒。 */
    private static long panoramaStartNanos;

    /** 全景转一圈要多久（秒）。100 秒一圈 = 3.6°/秒，加载十几秒能明显看出镜头在动。 */
    private static final double PANORAMA_TURN_SECONDS = 100.0;

    private SplashArt() {
    }

    /** 配置里的路径变了（或者第一次用）就重新加载。 */
    public static synchronized void reloadIfNeeded() {
        String configured = FdevoConfig.get().splashPath == null ? "" : FdevoConfig.get().splashPath.trim();
        if (configured.equals(loadedPath)) {
            return;
        }
        failed = false;
        // clear() 会把 loadedPath 一起清掉，所以「已加载标记」要在它之后写，避免每帧重读
        clear();
        loadedPath = configured;
        if (SplashCatalog.isPanorama(configured)) {
            // 内置全景走立方体贴图渲染（SplashPanorama），这里没有要解码的贴图帧
            FdevoAux.LOGGER.info("[fdevo_aux] 启动画面使用内置全景：{}", configured);
            return;
        }
        if (configured.isEmpty()) {
            return;
        }

        Path path = resolve(configured);
        if (path == null || !Files.exists(path)) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 启动画面文件/目录不存在：{}", configured);
            failed = true;
            return;
        }

        List<BufferedImage> images = new ArrayList<>();
        try {
            if (Files.isDirectory(path)) {
                List<Path> files;
                try (Stream<Path> stream = Files.list(path)) {
                    files = stream.filter(SplashCatalog::looksLikeImage).sorted().toList();
                }
                for (Path file : files) {
                    if (images.size() >= MAX_FRAMES) {
                        break;
                    }
                    images.addAll(readFrames(file, MAX_FRAMES - images.size()));
                }
            } else if (SplashCatalog.looksLikeImage(path)) {
                images.addAll(readFrames(path, MAX_FRAMES));
            } else {
                FdevoAux.LOGGER.warn("[fdevo_aux] 启动画面格式不认识（支持 png/jpg/gif 与帧序列目录）：{}", path);
            }
        } catch (Exception e) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 读取启动画面失败：{}", path, e);
            failed = true;
            return;
        }

        if (images.isEmpty()) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 启动画面没有读出任何一帧：{}", path);
            failed = true;
            return;
        }

        upload(images);
        frameIndex = 0;
        lastFrameAt = 0L;
        FdevoAux.LOGGER.info("[fdevo_aux] 自定义启动画面就绪：{} 帧，{}x{}，来源 {}",
                FRAME_IDS.size(), width, height, path);
    }

    /** 有没有可用的画面。 */
    public static synchronized boolean ready() {
        return !FRAME_IDS.isEmpty();
    }

    public static synchronized boolean failed() {
        return failed;
    }

    public static int frameCount() {
        return FRAME_IDS.size();
    }

    public static int artWidth() {
        return width;
    }

    public static int artHeight() {
        return height;
    }

    /** 当前应该画的那一帧（没加载好时返回 null）。 */
    public static Identifier currentTexture() {
        if (FRAME_IDS.isEmpty()) {
            return null;
        }
        return FRAME_IDS.get(Math.floorMod(frameIndex, FRAME_IDS.size()));
    }

    // ---------------- 全景模式（内置 CozyUI 全景，见 SplashPanorama） ----------------

    /** 全景开始计时（每帧由加载界面调用，只有第一次会真的记时间）。 */
    public static synchronized void tickPanorama() {
        if (panoramaStartNanos == 0L) {
            panoramaStartNanos = System.nanoTime();
        }
    }

    /** 当前环视角度（度，0..360）：按真实时间匀速转，跟帧率无关。 */
    public static synchronized float panoramaSpin() {
        if (panoramaStartNanos == 0L) {
            return 0.0f;
        }
        double seconds = (System.nanoTime() - panoramaStartNanos) / 1.0e9;
        return (float) ((seconds % PANORAMA_TURN_SECONDS) / PANORAMA_TURN_SECONDS * 360.0);
    }

    /** 按帧率推进动画（只有超过一帧时才有意义）。 */
    public static synchronized void tick(int fps) {
        if (FRAME_IDS.size() <= 1) {
            return;
        }
        long now = System.currentTimeMillis();
        long interval = Math.max(20L, 1000L / Math.max(1, fps));
        if (lastFrameAt == 0L || now - lastFrameAt >= interval) {
            lastFrameAt = now;
            frameIndex = (frameIndex + 1) % FRAME_IDS.size();
        }
    }

    /** 释放贴图（配置改路径时调用）。清掉已加载标记，下次绘制会重新读。 */
    public static synchronized void clear() {
        Minecraft mc = Minecraft.getInstance();
        for (Identifier id : FRAME_IDS) {
            try {
                mc.getTextureManager().release(id);
            } catch (Exception ignored) {
                // 贴图管理器已经重建过时直接忽略
            }
        }
        FRAME_IDS.clear();
        FRAME_TEXTURES.clear();
        loadedPath = "";
        width = 0;
        height = 0;
        frameIndex = 0;
        panoramaStartNanos = 0L;
    }

    // ---------------- 读帧 ----------------

    /**
     * 读一个文件里的画面：gif 读出全部帧（超过预算就均匀抽帧），普通图片只有一帧。
     *
     * @param budget 这次还能加进来多少帧
     */
    private static List<BufferedImage> readFrames(Path path, int budget) {
        List<BufferedImage> frames = new ArrayList<>();
        if (budget <= 0) {
            return frames;
        }
        if (!SplashCatalog.isGif(path)) {
            BufferedImage image = readSingle(path);
            if (image != null) {
                frames.add(image);
            }
            return frames;
        }

        try (ImageInputStream in = ImageIO.createImageInputStream(path.toFile())) {
            if (in == null) {
                return frames;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return frames;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, false, false);
                int count = 1;
                try {
                    count = Math.max(1, reader.getNumImages(true));
                } catch (Exception ignored) {
                    // 帧数读不出来就只读第一帧
                }
                int step = Math.max(1, (count + budget - 1) / budget);
                for (int i = 0; i < count && frames.size() < budget; i += step) {
                    try {
                        BufferedImage frame = reader.read(i);
                        if (frame != null) {
                            frames.add(frame);
                        }
                    } catch (Exception e) {
                        FdevoAux.LOGGER.warn("[fdevo_aux] gif 第 {} 帧读不出来：{}", i, path);
                        break;
                    }
                }
                if (!frames.isEmpty() && step > 1) {
                    FdevoAux.LOGGER.info("[fdevo_aux] gif 共 {} 帧，超过上限，每 {} 帧取一张：{}", count, step, path);
                }
            } finally {
                reader.dispose();
            }
        } catch (Exception e) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 读取 gif 失败：{}", path, e);
        }
        return frames;
    }

    private static BufferedImage readSingle(Path path) {
        try (InputStream in = Files.newInputStream(path)) {
            BufferedImage buffered = ImageIO.read(in);
            if (buffered == null) {
                FdevoAux.LOGGER.warn("[fdevo_aux] 读不出这张图（格式不支持？）：{}", path);
            }
            return buffered;
        } catch (Exception e) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 读取启动画面失败：{}", path, e);
            return null;
        }
    }

    // ---------------- 上传贴图 ----------------

    private static void upload(List<BufferedImage> images) {
        // 帧越多单帧越小：避免 30 张 1024x1024 把内存顶爆
        int limit = images.size() <= 4 ? 1024 : (images.size() <= 12 ? 768 : 512);
        Minecraft mc = Minecraft.getInstance();
        for (int i = 0; i < images.size(); i++) {
            final int frameNumber = i;
            NativeImage image = toNativeImage(downscale(images.get(i), limit));
            if (image == null) {
                continue;
            }
            if (width == 0) {
                width = image.getWidth();
                height = image.getHeight();
            }
            Identifier id = Identifier.fromNamespaceAndPath("fdevo_aux", "splash_frame_" + i);
            DynamicTexture texture = new DynamicTexture(() -> "fdevo_aux splash frame " + frameNumber, image);
            mc.getTextureManager().register(id, texture);
            FRAME_IDS.add(id);
            FRAME_TEXTURES.add(texture);
        }
    }

    private static NativeImage toNativeImage(BufferedImage buffered) {
        if (buffered == null) {
            return null;
        }
        int w = buffered.getWidth();
        int h = buffered.getHeight();
        NativeImage image = new NativeImage(w, h, true);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = buffered.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF;
                int r = (argb >> 16) & 0xFF;
                int g = (argb >> 8) & 0xFF;
                int b = argb & 0xFF;
                image.setPixelABGR(x, y, (a << 24) | (b << 16) | (g << 8) | r);
            }
        }
        return image;
    }

    private static Path resolve(String configured) {
        try {
            Path direct = Path.of(configured);
            if (direct.isAbsolute()) {
                return direct;
            }
            return Fsa.configDir().resolve(configured);
        } catch (Exception e) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 启动画面路径无效：{}", configured, e);
            return null;
        }
    }

    private static BufferedImage downscale(BufferedImage source, int limit) {
        int w = source.getWidth();
        int h = source.getHeight();
        int longest = Math.max(w, h);
        if (longest <= limit) {
            return source;
        }
        double scale = (double) limit / longest;
        int nw = Math.max(1, (int) Math.round(w * scale));
        int nh = Math.max(1, (int) Math.round(h * scale));
        BufferedImage target = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = target.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(source, 0, 0, nw, nh, null);
        } finally {
            g.dispose();
        }
        return target;
    }
}
