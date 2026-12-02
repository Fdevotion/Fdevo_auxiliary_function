package com.fdevo.aux.fsa.client;

import com.fdevo.aux.FdevoAux;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * 画「区块加载范围」——服务端（fca 的 {@code chunkTicketView} 规则）把被加载票覆盖的区块推过来，
 * 这里把**被加载的区块**画成一根根立方体柱子（16×320×16）。
 *
 * <p>几条规则：</p>
 * <ul>
 *   <li>立方体高度固定 -64 ~ 256（再和世界的实际高度取交集，避免越界）。</li>
 *   <li>只画**玩家模拟距离**（simulation distance）以内的区块，远的不画。</li>
 *   <li>区块特别多时只画描边（不铺半透明墙面），省一点填充率。</li>
 * </ul>
 */
public final class ChunkViewClient {

    private static final Identifier CHANNEL =
            Identifier.fromNamespaceAndPath("fdevo-carpet-addition", "chunk_ticket_view");

    private static final CustomPacketPayload.Type<ChunkView> TYPE =
            new CustomPacketPayload.Type<>(CHANNEL);

    /** 收包用的宽类型，原因同 {@code ObserverZoneClient#RECEIVE_TYPE}。 */
    private static final CustomPacketPayload.Type<CustomPacketPayload> RECEIVE_TYPE =
            new CustomPacketPayload.Type<>(CHANNEL);

    private static final StreamCodec<RegistryFriendlyByteBuf, ChunkView> CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeUtf(payload.dimension, 128);
                buf.writeVarInt(payload.chunkX.length);
                for (int i = 0; i < payload.chunkX.length; i++) {
                    buf.writeVarInt(payload.chunkX[i]);
                    buf.writeVarInt(payload.chunkZ[i]);
                    buf.writeByte(payload.strong.length > i && payload.strong[i] != 0 ? 1 : 0);
                }
            },
            buf -> {
                String dimension = buf.readUtf(128);
                int size = buf.readVarInt();
                int[] xs = new int[size];
                int[] zs = new int[size];
                byte[] strong = new byte[size];
                for (int i = 0; i < size; i++) {
                    xs[i] = buf.readVarInt();
                    zs[i] = buf.readVarInt();
                    strong[i] = buf.readByte();
                }
                return new ChunkView(dimension, xs, zs, strong);
            });

    /** 装了 fdevo-carpet-addition 时收到的是它的 record（字段同构），反射转成我们自己的。 */
    private static ChunkView toView(Object payload) {
        if (payload instanceof ChunkView own) {
            return own;
        }
        try {
            Class<?> type = payload.getClass();
            String dimension = (String) type.getMethod("dimension").invoke(payload);
            int[] xs = (int[]) type.getMethod("chunkX").invoke(payload);
            int[] zs = (int[]) type.getMethod("chunkZ").invoke(payload);
            byte[] strong = new byte[xs.length];
            try {
                Object raw = type.getMethod("strong").invoke(payload);
                if (raw instanceof byte[] flags) {
                    strong = flags;
                }
            } catch (NoSuchMethodException ignored) {
                // 老版本 fca 的载荷没有强/弱标记，全部按弱加载画
            }
            return new ChunkView(dimension, xs, zs, strong);
        } catch (ReflectiveOperationException e) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 无法解析区块加载范围载荷 {}，已跳过", payload.getClass().getName());
            return null;
        }
    }

    /** 开发验收专用：跳过“模拟距离”过滤，方便造数据截图。 */
    private static boolean debugBypassFilter;

    private static volatile List<Chunk> chunks = List.of();
    private static volatile String dimension = "";

    private ChunkViewClient() {
    }

    public static void init() {
        // 地毯附加包自己会注册同一个载荷类型；两边都注册会抛
        // "Packet type ... is already registered!"，所以有 fca 时交给它注册。
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("fdevo-carpet-addition")) {
            PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC);
        }
        ClientPlayNetworking.registerGlobalReceiver(RECEIVE_TYPE, (payload, context) ->
                context.client().execute(() -> {
                    ChunkView view = toView(payload);
                    if (view != null) {
                        apply(view);
                    }
                }));
        LevelRenderEvents.BEFORE_GIZMOS.register(ChunkViewClient::render);
    }

    private static void apply(ChunkView payload) {
        dimension = payload.dimension;
        if (payload.chunkX.length == 0) {
            chunks = List.of();
            return;
        }
        List<Chunk> single = new ArrayList<>(payload.chunkX.length);
        for (int i = 0; i < payload.chunkX.length; i++) {
            boolean strong = payload.strong.length > i && payload.strong[i] != 0;
            single.add(new Chunk(payload.chunkX[i], payload.chunkZ[i], strong));
        }
        chunks = List.copyOf(single);
    }

    /** 玩家当前的模拟距离（单人取集成服务器，多人取客户端选项）。 */
    public static int simulationDistance(Minecraft mc) {
        try {
            if (mc.getSingleplayerServer() != null) {
                return mc.getSingleplayerServer().getPlayerList().getSimulationDistance();
            }
        } catch (RuntimeException ignored) {
            // 单人服务器还没起来时回退到客户端选项
        }
        return mc.options.simulationDistance().get();
    }

    private static void render(LevelRenderContext ctx) {
        if (!FsaConfigs.CHUNK_VIEW.getBooleanValue()) {
            return;
        }
        List<Chunk> current = chunks;
        if (current.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        if (!mc.level.dimension().identifier().toString().equals(dimension)) {
            return;
        }
        var camera = ctx.levelState().cameraRenderState;
        if (camera == null || !camera.initialized) {
            return;
        }

        com.fdevo.aux.config.ChunkViewMode mode =
                (com.fdevo.aux.config.ChunkViewMode) com.fdevo.aux.config.MaLiConfigs.CHUNK_VIEW_MODE.getOptionListValue();
        int weakColor = 0xFF000000 | (FsaConfigs.CHUNK_VIEW_COLOR.getIntegerValue() & 0x00FFFFFF);
        int strongColor = 0xFF000000 | (com.fdevo.aux.config.MaLiConfigs.CHUNK_VIEW_STRONG_COLOR.getIntegerValue() & 0x00FFFFFF);

        // 立方体高度：固定 -64 ~ 256（再和世界实际高度取交集，避免越界）
        double y0 = Math.max(mc.level.getMinY(), -64);
        double y1 = Math.min(mc.level.getMaxY(), 256);
        double height = Math.max(1.0, y1 - y0);

        List<Chunk> visible = current;
        if (!debugBypassFilter) {
            int radius = simulationDistance(mc);
            visible = filterChunks(current, mc.player.chunkPosition().x(), mc.player.chunkPosition().z(), radius);
        }
        if (visible.isEmpty()) {
            return;
        }

        // 先把每块是不是强加载算好（「非玩家票都算强加载」开关在这里生效）
        boolean anyStrong = com.fdevo.aux.config.MaLiConfigs.CHUNK_VIEW_STRONG_ANY.getBooleanValue();
        java.util.Map<Long, Boolean> strongMap = new java.util.HashMap<>(visible.size() * 2);
        for (Chunk chunk : visible) {
            strongMap.put(chunkKey(chunk.x, chunk.z), chunk.strong || anyStrong);
        }

        // 连体消隐要按“同色”来做：强加载和弱加载是两种颜色，它们之间那条缝必须看得见，
        // 否则强加载会整块被弱加载“糊住”，只剩一个顶面。
        java.util.Set<Long> strongGroup = new java.util.HashSet<>();
        java.util.Set<Long> weakGroup = new java.util.HashSet<>();
        for (var entry : strongMap.entrySet()) {
            (entry.getValue() ? strongGroup : weakGroup).add(entry.getKey());
        }

        for (Chunk chunk : visible) {
            boolean strong = Boolean.TRUE.equals(strongMap.get(chunkKey(chunk.x, chunk.z)));
            if (strong ? !mode.showsStrong() : !mode.showsWeak()) {
                continue;
            }
            long key = chunkKey(chunk.x, chunk.z);
            int faces = faceMask(strong ? strongGroup : weakGroup, key, chunk.x, chunk.z);
            int corners = cornerMask(faces);
            int color = strong ? strongColor : weakColor;
            BoxMeshRenderer.renderFaces(ctx, chunk.x * 16.0, y0, chunk.z * 16.0, height, color, faces, corners);
        }
    }

    /** 只留玩家周围 radius 格区块以内的（切比雪夫距离 ≤ radius）。 */
    private static List<Chunk> filterChunks(List<Chunk> in, int px, int pz, int radius) {
        List<Chunk> out = new ArrayList<>(in.size());
        for (Chunk chunk : in) {
            if (Math.abs(chunk.x - px) <= radius && Math.abs(chunk.z - pz) <= radius) {
                out.add(chunk);
            }
        }
        return out;
    }

    private static long chunkKey(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    /**
     * 这一块要画哪几面：只有**邻居没被加载**的那一面才露在外面，连体的内部面直接省掉。
     * 顶面一直画（俯视时能看出范围）。
     */
    static int faceMask(java.util.Set<Long> loaded, int x, int z) {
        return faceMask(loaded, chunkKey(x, z), x, z);
    }

    /** 同上，但用调用方已经算好的 key（避免每面重复算一次）。 */
    static int faceMask(java.util.Set<Long> loaded, long selfKey, int x, int z) {
        int mask = BoxMeshRenderer.FACE_TOP;
        if (!loaded.contains(chunkKey(x, z - 1))) {
            mask |= BoxMeshRenderer.FACE_NORTH;
        }
        if (!loaded.contains(chunkKey(x, z + 1))) {
            mask |= BoxMeshRenderer.FACE_SOUTH;
        }
        if (!loaded.contains(chunkKey(x + 1, z))) {
            mask |= BoxMeshRenderer.FACE_EAST;
        }
        if (!loaded.contains(chunkKey(x - 1, z))) {
            mask |= BoxMeshRenderer.FACE_WEST;
        }
        return mask;
    }

    /** 只在「凸角」画竖直立柱：两个相邻方向都露在外面。 */
    static int cornerMask(int faces) {
        int mask = 0;
        if ((faces & (BoxMeshRenderer.FACE_NORTH | BoxMeshRenderer.FACE_WEST))
                == (BoxMeshRenderer.FACE_NORTH | BoxMeshRenderer.FACE_WEST)) {
            mask |= BoxMeshRenderer.CORNER_X0_Z0;
        }
        if ((faces & (BoxMeshRenderer.FACE_NORTH | BoxMeshRenderer.FACE_EAST))
                == (BoxMeshRenderer.FACE_NORTH | BoxMeshRenderer.FACE_EAST)) {
            mask |= BoxMeshRenderer.CORNER_X1_Z0;
        }
        if ((faces & (BoxMeshRenderer.FACE_SOUTH | BoxMeshRenderer.FACE_EAST))
                == (BoxMeshRenderer.FACE_SOUTH | BoxMeshRenderer.FACE_EAST)) {
            mask |= BoxMeshRenderer.CORNER_X1_Z1;
        }
        if ((faces & (BoxMeshRenderer.FACE_SOUTH | BoxMeshRenderer.FACE_WEST))
                == (BoxMeshRenderer.FACE_SOUTH | BoxMeshRenderer.FACE_WEST)) {
            mask |= BoxMeshRenderer.CORNER_X0_Z1;
        }
        return mask;
    }

    /** 开发验收专用：按给定玩家区块与半径圈出来的区块数。 */
    public static int debugFilteredCount(int px, int pz, int radius) {
        return filterChunks(chunks, px, pz, radius).size();
    }

    /** 开发验收专用：强/弱两组分开消隐后，某一块要画哪几面。 */
    public static int debugFaceMaskGroup(int[] chunkX, int[] chunkZ, byte[] strong, int x, int z) {
        java.util.Set<Long> strongGroup = new java.util.HashSet<>();
        java.util.Set<Long> weakGroup = new java.util.HashSet<>();
        for (int i = 0; i < chunkX.length; i++) {
            (strong[i] != 0 ? strongGroup : weakGroup).add(chunkKey(chunkX[i], chunkZ[i]));
        }
        for (int i = 0; i < chunkX.length; i++) {
            if (chunkX[i] == x && chunkZ[i] == z) {
                return faceMask(strong[i] != 0 ? strongGroup : weakGroup, x, z);
            }
        }
        return 0;
    }

    /** 开发验收专用：给定一组区块，算某一块要画哪几面（验证“连体”的内部面被去掉）。 */
    public static int debugFaceMask(int[] chunkX, int[] chunkZ, int x, int z) {
        java.util.Set<Long> loaded = new java.util.HashSet<>();
        for (int i = 0; i < chunkX.length; i++) {
            loaded.add(chunkKey(chunkX[i], chunkZ[i]));
        }
        return faceMask(loaded, x, z);
    }

    public static void debugSetChunks(String dimensionId, int[] chunkX, int[] chunkZ) {
        debugSetChunks(dimensionId, chunkX, chunkZ, null);
    }

    /** 开发验收专用：可以指定哪些区块算“强加载”。 */
    public static void debugSetChunks(String dimensionId, int[] chunkX, int[] chunkZ, byte[] strong) {
        debugBypassFilter = true;
        byte[] flags = strong != null ? strong : new byte[chunkX.length];
        apply(new ChunkView(dimensionId, chunkX, chunkZ, flags));
        if (dimension.isEmpty()) {
            dimension = dimensionId;
        }
    }

    /** 开发验收专用：当前数据里强加载 / 弱加载区块各有几个。 */
    public static int debugStrongCount() {
        int count = 0;
        for (Chunk chunk : chunks) {
            if (chunk.strong) {
                count++;
            }
        }
        return count;
    }

    public static int debugWeakCount() {
        int count = 0;
        for (Chunk chunk : chunks) {
            if (!chunk.strong) {
                count++;
            }
        }
        return count;
    }

    /** 仅供开发验收使用：清掉区块视图。 */
    public static void debugClearChunks() {
        debugBypassFilter = false;
        chunks = List.of();
        dimension = "";
    }

    /** 一个被加载的区块；{@code strong} = 由常驻票（forceload / AMS 加载器）撑起来的。 */
    private record Chunk(int x, int z, boolean strong) {
    }

    /** 与 fca 的 {@code ChunkTicketViewPayload} 一一对应的载荷。 */
    private record ChunkView(String dimension, int[] chunkX, int[] chunkZ, byte[] strong)
            implements CustomPacketPayload {

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
