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

    /** 内置视频最多多少帧：jar 里现在是 24fps × 5 秒 = 120 张，留点余量给以后换长一点的片。 */
    public static final int VIDEO_MAX_FRAMES = 240;

    private static final List<Identifier> FRAME_IDS = new ArrayList<>();
    private static final List<DynamicTexture> FRAME_TEXTURES = new ArrayList<>();

    private static String loadedPath = "";
    private static int width;
    private static int height;
    private static int frameIndex;
    private static long lastFrameAt;
    private static boolean failed;

    /** 内置视频自带的帧率（manifest 里写的 10fps）；图标/帧序列模式用配置里的帧率。 */
    private static int videoFps;

    // ---------------- 内置视频的流式播放 ----------------
    /*
     * 原画质（1920x1080）+ 几十帧 = 每帧 8MB 贴图，全塞显存要 300MB，加载界面直接爆。
     * 所以视频改成「显存里只留一张贴图」：后台线程按顺序解码下一帧，主线程到点就把解码好的
     * 图换成贴图内容再 upload()，解码（几十毫秒）不在渲染线程上做。
     */
    private static final Identifier VIDEO_ID = Identifier.fromNamespaceAndPath(FdevoAux.MOD_ID, "splash_video");

    private static DynamicTexture videoTexture;
    private static int videoFrames;
    private static int videoShown = -1;
    private static long videoStartNanos;
    private static volatile boolean videoRunning;
    private static int videoCursor;
    /** 播放位置（渲染线程算出来的目标帧），解码线程用来追帧，避免落后时一直播旧画面。 */
    private static volatile int videoWanted = -1;
    private static Thread videoWorker;
    private static long decodeTotalNanos;
    private static int decodeCount;
    private static final java.util.ArrayDeque<Decoded> VIDEO_QUEUE = new java.util.ArrayDeque<>();

    private record Decoded(int index, com.mojang.blaze3d.platform.NativeImage image) {
    }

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

        if (SplashCatalog.isVideo(configured)) {
            // 内置视频：帧已经转好放在 jar 里，直接从资源管理器读，不碰玩家目录
            loadBuiltinVideo();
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
        return !FRAME_IDS.isEmpty() || videoTexture != null;
    }

    public static synchronized boolean failed() {
        return failed;
    }

    public static int frameCount() {
        return videoTexture != null ? videoFrames : FRAME_IDS.size();
    }

    public static int artWidth() {
        if (videoTexture != null) {
            return videoTexture.getPixels().getWidth();
        }
        return width;
    }

    public static int artHeight() {
        if (videoTexture != null) {
            return videoTexture.getPixels().getHeight();
        }
        return height;
    }

    /** 当前应该画的那一帧（没加载好时返回 null）。 */
    public static Identifier currentTexture() {
        if (videoTexture != null) {
            return VIDEO_ID;
        }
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

    /** 按帧率推进动画（只有超过一帧时才有意义）。内置视频用 manifest 里的帧率，其余用配置的。 */
    public static synchronized void tick(int fps) {
        if (videoTexture != null) {
            tickVideo();
            return;
        }
        if (FRAME_IDS.size() <= 1) {
            return;
        }
        int useFps = videoFps > 0 ? videoFps : fps;
        long now = System.currentTimeMillis();
        long interval = Math.max(20L, 1000L / Math.max(1, useFps));
        if (lastFrameAt == 0L || now - lastFrameAt >= interval) {
            lastFrameAt = now;
            frameIndex = (frameIndex + 1) % FRAME_IDS.size();
        }
    }

    /**
     * 内置视频的推进：按真实时间算「现在该是第几帧」，把后台解好的那张换成贴图内容。
     *
     * <p>连续丢帧也不影响观感（加载界面本来就只看几秒），比在渲染线程解码稳妥得多。</p>
     */
    private static void tickVideo() {
        if (videoFrames <= 0) {
            return;
        }
        if (videoStartNanos == 0L) {
            videoStartNanos = System.nanoTime();
        }
        long elapsed = System.nanoTime() - videoStartNanos;
        int target = (int) ((elapsed / 1_000_000_000L) * Math.max(1, videoFps) % videoFrames);
        videoWanted = target;
        if (target == videoShown) {
            return;
        }
        Decoded picked = null;
        synchronized (VIDEO_QUEUE) {
            // 取「不晚于目标帧」里最新的一帧：解码慢时允许丢帧，但绝不卡在某一帧不动。
            while (!VIDEO_QUEUE.isEmpty() && VIDEO_QUEUE.peekFirst().index() <= target) {
                Decoded next = VIDEO_QUEUE.pollFirst();
                if (picked != null) {
                    picked.image().close(); // 被跳过的那帧立刻释放，别攒着占内存
                }
                picked = next;
            }
        }
        if (picked == null) {
            // 解码还没追上，这一帧先维持上一张，不闪
            return;
        }
        videoTexture.setPixels(picked.image());
        videoTexture.upload();
        videoShown = target;
    }

    /** 释放贴图（配置改路径时调用）。清掉已加载标记，下次绘制会重新读。 */
    public static synchronized void clear() {
        Minecraft mc = Minecraft.getInstance();
        stopVideo();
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
        videoFps = 0;
        panoramaStartNanos = 0L;
    }

    private static void stopVideo() {
        videoRunning = false;
        Thread worker = videoWorker;
        videoWorker = null;
        if (worker != null) {
            worker.interrupt();
        }
        synchronized (VIDEO_QUEUE) {
            for (Decoded decoded : VIDEO_QUEUE) {
                try {
                    decoded.image().close();
                } catch (Exception ignored) {
                    // 已经关过的就不管了
                }
            }
            VIDEO_QUEUE.clear();
        }
        if (videoTexture != null) {
            try {
                Minecraft.getInstance().getTextureManager().release(VIDEO_ID);
            } catch (Exception ignored) {
                // 资源重载后贴图管理器里已经没有它
            }
            videoTexture = null;
        }
        videoFrames = 0;
        videoShown = -1;
        videoStartNanos = 0L;
        videoCursor = 0;
        videoWanted = -1;
    }

    // ---------------- 内置视频（jar 里预转好的 jpg 帧） ----------------

    private static final String VIDEO_DIR = "splash/video/";

    /**
     * 读 {@code assets/fdevo_aux/splash/video} 里的 manifest.json 与 frame_000.jpg…
     *
     * <p>视频是离线用 ffmpeg 从 mp4 里抽好帧再打进 jar 的（见 tools/extract_video.py），
     * 运行期不需要任何解码库，也不占播放器的 CPU。</p>
     */
    private static void loadBuiltinVideo() {
        Minecraft mc = Minecraft.getInstance();
        int declaredFrames = SplashCatalog.VIDEO.frames();
        int declaredWidth = SplashCatalog.VIDEO.width();
        int declaredHeight = SplashCatalog.VIDEO.height();
        int fps = 10;
        try {
            net.minecraft.server.packs.resources.Resource manifest = mc.getResourceManager()
                    .getResource(Identifier.fromNamespaceAndPath(FdevoAux.MOD_ID, VIDEO_DIR + "manifest.json"))
                    .orElse(null);
            if (manifest != null) {
                com.google.gson.JsonObject json;
                try (InputStream in = manifest.open()) {
                    json = com.google.gson.JsonParser.parseReader(
                            new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                }
                if (json.has("frames")) {
                    declaredFrames = json.get("frames").getAsInt();
                }
                if (json.has("fps")) {
                    fps = json.get("fps").getAsInt();
                }
                if (json.has("width")) {
                    declaredWidth = json.get("width").getAsInt();
                }
                if (json.has("height")) {
                    declaredHeight = json.get("height").getAsInt();
                }
            }
        } catch (Exception e) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 读内置视频 manifest 失败，按默认值加载", e);
        }
        videoFps = Math.max(1, fps);
        videoFrames = Math.max(1, Math.min(declaredFrames, VIDEO_MAX_FRAMES));

        // 只占一张贴图（1080p 一帧 8MB），帧由后台线程按顺序解码
        try {
            videoTexture = new DynamicTexture("fdevo_aux splash video",
                    Math.max(2, declaredWidth), Math.max(2, declaredHeight), false);
            mc.getTextureManager().register(VIDEO_ID, videoTexture);
        } catch (Exception e) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 内置视频贴图建立失败", e);
            videoTexture = null;
            failed = true;
            return;
        }
        videoShown = -1;
        videoStartNanos = 0L;
        videoCursor = 0;
        // 第一帧同步解好再返回：加载界面的第一次绘制就有画面，不会先黑/先红一下
        com.mojang.blaze3d.platform.NativeImage first = decodeVideoFrame(0);
        if (first == null) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 内置视频第一帧解不出来");
            failed = true;
            return;
        }
        videoTexture.setPixels(first);
        videoTexture.upload();
        videoShown = 0;
        videoCursor = videoFrames <= 1 ? 0 : 1;
        startVideoWorker();
        FdevoAux.LOGGER.info("[fdevo_aux] 内置启动动画就绪（流式播放）：{} 帧，{}x{}，{}fps",
                videoFrames, declaredWidth, declaredHeight, videoFps);
    }

    /** 后台解码线程：按顺序解帧塞进最多 3 帧的队列，主线程取用。 */
    private static void startVideoWorker() {
        videoRunning = true;
        Thread worker = new Thread(() -> {
            while (videoRunning) {
                // 追帧：如果已经落后播放位置太多（加载卡顿时经常发生），直接跳到当前该显示的那帧，
                // 否则会一直从很旧的位置往后解，玩家看到的就是「画面几乎不动」。
                int want = videoWanted;
                if (want >= 0) {
                    int gap = (want - videoCursor + videoFrames) % videoFrames;
                    if (gap > 2) {
                        videoCursor = want;
                    }
                }
                synchronized (VIDEO_QUEUE) {
                    if (VIDEO_QUEUE.size() >= 3) {
                        try {
                            VIDEO_QUEUE.wait(20L);
                        } catch (InterruptedException e) {
                            return;
                        }
                        continue;
                    }
                }
                int index = videoCursor;
                long decodeStart = System.nanoTime();
                com.mojang.blaze3d.platform.NativeImage image = decodeVideoFrame(index);
                if (image == null) {
                    try {
                        Thread.sleep(100L);
                    } catch (InterruptedException e) {
                        return;
                    }
                    continue;
                }
                long decodeNanos = System.nanoTime() - decodeStart;
                decodeTotalNanos += decodeNanos;
                if (++decodeCount == 5) {
                    FdevoAux.LOGGER.info("[fdevo_aux] 内置视频解码耗时：平均 {}ms/帧（{}fps 需要 < {}ms）",
                            String.format("%.1f", decodeTotalNanos / 5 / 1.0e6), videoFps,
                            Math.max(1, 1000 / Math.max(1, videoFps)));
                }
                synchronized (VIDEO_QUEUE) {
                    VIDEO_QUEUE.addLast(new Decoded(index, image));
                }
                videoCursor = (videoCursor + 1) % videoFrames;
            }
        }, "fdevo-splash-video");
        worker.setDaemon(true);
        worker.setPriority(Thread.NORM_PRIORITY + 1); // 加载界面就这么几秒，解码别被资源加载挤没了
        videoWorker = worker;
        worker.start();
    }

    /** 从 jar 里解出第 index 帧（播放线程调用，不在渲染线程上）。 */
    private static com.mojang.blaze3d.platform.NativeImage decodeVideoFrame(int index) {
        Identifier id = Identifier.fromNamespaceAndPath(FdevoAux.MOD_ID,
                String.format("%s/frame_%03d.jpg", VIDEO_DIR, index));
        try {
            net.minecraft.server.packs.resources.Resource resource = Minecraft.getInstance()
                    .getResourceManager().getResource(id).orElse(null);
            if (resource == null) {
                FdevoAux.LOGGER.warn("[fdevo_aux] 内置视频缺帧：{}", id);
                return null;
            }
            try (InputStream in = resource.open()) {
                BufferedImage image = ImageIO.read(in);
                return image == null ? null : toNativeImage(image);
            }
        } catch (Exception e) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 内置视频第 {} 帧解码失败", index, e);
            return null;
        }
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
        // 帧越多单帧越小：避免一堆大图把显存顶爆
        // 30 帧 x 1024x576 x 4B ≈ 70MB，加载界面撤掉后 ClientEvents 会主动释放
        int limit = images.size() <= 4 ? 2048 : (images.size() <= 12 ? 1536 : (images.size() <= 30 ? 1024 : 512));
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
