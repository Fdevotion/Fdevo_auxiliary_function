package com.fdevo.aux.config;

import com.fdevo.aux.FdevoAux;
import com.fdevo.aux.fsa.Fsa;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * 扫描 {@code config/fdevo_aux/splash}，把里面的图片文件与帧序列目录做成配置界面「启动画面」下拉框的选项。
 *
 * <p>玩家不用手打路径：把图丢进这个文件夹，打开配置界面就能在下拉框里挑。
 * 每一项都带尺寸和帧数（用 ImageIO 的 reader 只读文件头，不解码整张图），
 * 所以选之前就知道它多大、是不是动图。</p>
 */
public final class SplashCatalog {

    /** 一次扫描最多列出多少项（下拉框里塞几百行没法用）。 */
    private static final int MAX_ENTRIES = 64;

    /**
     * 内置素材的路径标记：CozyUI 的雪山全景（6 张立方体贴图打包在 jar 里）。
     * 以 {@code builtin:} 开头，和玩家素材目录里的相对路径区分开。
     */
    public static final String COZY_PANORAMA = "builtin:cozy_panorama";

    /** 内置全景这一项本身（扫描结果里恒在第二位，紧挨「不使用文件」）。 */
    public static final SplashEntry COZY = new SplashEntry(COZY_PANORAMA, 1024, 1024, 6, true);

    /**
     * 内置启动动画（视频）：把 mp4 里的一段预先转成 60 张 jpg 塞进 jar，
     * 加载界面里循环播放，玩家不用自己转码。
     */
    public static final String BUILTIN_VIDEO = "builtin:video";

    /** 内置视频这一项（512x288、10fps、60 帧 ≈ 6 秒）。 */
    public static final SplashEntry VIDEO = new SplashEntry(BUILTIN_VIDEO, 1920, 1080, 144, true);

    private static volatile List<SplashEntry> entries = List.of(SplashEntry.NONE);

    private SplashCatalog() {
    }

    /** 启动画面素材目录：{@code config/fdevo_aux/splash}。 */
    public static Path dir() {
        return Fsa.configDir().resolve("splash");
    }

    /** 当前扫描结果（第一项永远是「不使用文件」）。 */
    public static List<SplashEntry> entries() {
        return entries;
    }

    /**
     * 重新扫一遍素材目录。配置界面打开时、配置载入时各调一次就够了。
     *
     * @return 新的选项列表（第一项是 {@link SplashEntry#NONE}）
     */
    public static synchronized List<SplashEntry> rescan() {
        List<SplashEntry> list = new ArrayList<>();
        list.add(SplashEntry.NONE);
        // 内置素材不依赖玩家目录，恒在前面：装上模组就能选
        list.add(COZY);
        list.add(VIDEO);

        Path dir = dir();
        try {
            if (Files.isDirectory(dir)) {
                List<Path> found;
                try (Stream<Path> stream = Files.list(dir)) {
                    found = stream
                            .filter(path -> Files.isDirectory(path) || looksLikeImage(path))
                            .sorted()
                            .limit(MAX_ENTRIES)
                            .toList();
                }
                for (Path path : found) {
                    SplashEntry entry = describe(path);
                    if (entry != null) {
                        list.add(entry);
                    }
                }
            }
        } catch (Exception e) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 扫描启动画面目录失败：{}", dir, e);
        }

        entries = List.copyOf(list);
        return entries;
    }

    /** 路径 → 选项；不在扫描结果里（例如 json 里留着老路径）就造一个「读不到」的占位项。 */
    public static SplashEntry byPath(String path) {
        String wanted = normalize(path);
        if (wanted.isEmpty()) {
            return SplashEntry.NONE;
        }
        if (wanted.equals(COZY_PANORAMA)) {
            return COZY;
        }
        if (wanted.equals(BUILTIN_VIDEO)) {
            return VIDEO;
        }
        for (SplashEntry entry : entries) {
            if (entry.path().equals(wanted)) {
                return entry;
            }
        }
        return new SplashEntry(wanted, 0, 0, 0, false);
    }

    /** 这个路径是不是「内置全景」那一项（走立方体贴图渲染，而不是当图片贴上去）。 */
    public static boolean isPanorama(String path) {
        return path != null && path.trim().equals(COZY_PANORAMA);
    }

    /** 这个路径是不是「内置视频」那一项（从 jar 里读 60 张预先转好的 jpg）。 */
    public static boolean isVideo(String path) {
        return path != null && path.trim().equals(BUILTIN_VIDEO);
    }

    /** 素材是玩家自己的图片/帧序列目录（需要解码成贴图帧）。内置视频也从资源里读帧。 */
    public static boolean isImageSource(String path) {
        return path != null && !path.trim().isEmpty() && !isPanorama(path);
    }

    /** 下拉框遍历用：按当前扫描顺序取上/下一项。 */
    static SplashEntry cycle(SplashEntry current, boolean forward) {
        List<SplashEntry> list = ensureContains(current);
        int index = list.indexOf(current);
        if (index < 0) {
            return list.get(0);
        }
        return list.get(Math.floorMod(index + (forward ? 1 : -1), list.size()));
    }

    /**
     * 当前值不在扫描结果里（素材是刚拷进文件夹的）时先重扫一次，还不能命中就给它补一个占位项，
     * 保证 cycle 永远有下一项，不会卡住下拉框。
     */
    private static List<SplashEntry> ensureContains(SplashEntry current) {
        List<SplashEntry> list = entries;
        if (current == null || list.contains(current)) {
            return list;
        }
        rescan();
        list = entries;
        if (list.contains(current)) {
            return list;
        }
        List<SplashEntry> extended = new ArrayList<>(list);
        extended.add(current);
        entries = List.copyOf(extended);
        return entries;
    }

    private static SplashEntry describe(Path path) {
        String relative = relative(path);
        if (Files.isDirectory(path)) {
            List<Path> frames = new ArrayList<>();
            try (Stream<Path> stream = Files.list(path)) {
                stream.filter(SplashCatalog::looksLikeImage).sorted().forEach(frames::add);
            } catch (Exception e) {
                FdevoAux.LOGGER.warn("[fdevo_aux] 读取帧序列目录失败：{}", path, e);
                return new SplashEntry(relative, 0, 0, 0, false);
            }
            if (frames.isEmpty()) {
                return new SplashEntry(relative, 0, 0, 0, false);
            }
            Size first = probe(frames.get(0));
            if (first == null) {
                return new SplashEntry(relative, 0, 0, frames.size(), false);
            }
            return new SplashEntry(relative, first.width(), first.height(), frames.size(), true);
        }

        Size size = probe(path);
        if (size == null) {
            return new SplashEntry(relative, 0, 0, 0, false);
        }
        return new SplashEntry(relative, size.width(), size.height(), size.frames(), true);
    }

    /** 只读文件头拿宽高与帧数（gif 才算帧数，普通图固定 1 帧）。 */
    private static Size probe(Path path) {
        try (ImageInputStream in = ImageIO.createImageInputStream(path.toFile())) {
            if (in == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, false, false);
                // 先数帧再看尺寸：gif 的 getNumImages 需要从头扫一遍，先读宽高会让它只返回 1
                int frames = 1;
                if (isGif(path)) {
                    try {
                        frames = Math.max(1, reader.getNumImages(true));
                    } catch (Exception ignored) {
                        // 有些 gif 的帧数读不出来，按单帧处理
                    }
                }
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                return new Size(width, height, frames);
            } finally {
                reader.dispose();
            }
        } catch (Exception e) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 读取启动画面信息失败：{}", path, e);
            return null;
        }
    }

    private static String relative(Path path) {
        try {
            Path base = Fsa.configDir();
            if (path.normalize().startsWith(base.normalize())) {
                return base.normalize().relativize(path.normalize()).toString().replace('\\', '/');
            }
        } catch (Exception ignored) {
            // 跨盘符之类的路径没法相对化，直接用绝对路径
        }
        return path.toString().replace('\\', '/');
    }

    private static String normalize(String path) {
        if (path == null) {
            return "";
        }
        return path.trim().replace('\\', '/');
    }

    public static boolean looksLikeImage(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg")
                || name.endsWith(".gif");
    }

    public static boolean isGif(Path path) {
        return path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".gif");
    }

    private record Size(int width, int height, int frames) {
    }
}
