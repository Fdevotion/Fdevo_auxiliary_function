package com.fdevo.aux.fsa.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import com.fdevo.aux.FdevoAux;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.shapes.Shapes;

/**
 * 画 Fdevo Carpet Addition 的侦测器选区红框。
 *
 * <p>选区本来就在服务端（fca 那边判定侦测器要不要静默），所以这里只做两件事：
 * 收 fca 推过来的两个角，然后在世界里画一个立方体线框。颜色和开关走生存助手的配置页。</p>
 *
 * <p>载荷格式必须和 fca 的 {@code ObserverZonePayload} 完全一致（boolean、维度字符串、两个
 * BlockPos）；fca 没装时不注册接收器，游戏照常启动。</p>
 */
public final class ObserverZoneClient {

    private static final Identifier CHANNEL =
            Identifier.fromNamespaceAndPath("fdevo-carpet-addition", "observer_zone");

    private static final CustomPacketPayload.Type<ZoneBox> TYPE =
            new CustomPacketPayload.Type<>(CHANNEL);

    /**
     * 收包用的「宽」类型：装了地毯附加包时，这个 id 上注册的是它的载荷类，
     * 如果按 {@code Type<ZoneBox>} 注册接收器，Fabric 会在调用我们之前就强转失败
     * （ClassCastException: ObserverZonePayload cannot be cast to ZoneBox）。用宽类型接住再自己解析。
     */
    private static final CustomPacketPayload.Type<CustomPacketPayload> RECEIVE_TYPE =
            new CustomPacketPayload.Type<>(CHANNEL);

    private static final StreamCodec<RegistryFriendlyByteBuf, ZoneBox> CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeBoolean(payload.present);
                buf.writeUtf(payload.dimension, 128);
                buf.writeBlockPos(payload.min);
                buf.writeBlockPos(payload.max);
            },
            buf -> new ZoneBox(buf.readBoolean(), buf.readUtf(128),
                    buf.readBlockPos(), buf.readBlockPos()));

    /**
     * 装了 fdevo-carpet-addition 时，这个通道的载荷类由它注册，客户端收到的是它的 record，
     * 不能直接当成本类的 ZoneBox 用 —— 字段同构（present/dimension/min/max），反射读出来即可。
     */
    private static ZoneBox toBox(Object payload) {
        if (payload instanceof ZoneBox own) {
            return own;
        }
        try {
            Class<?> type = payload.getClass();
            boolean present = (boolean) type.getMethod("present").invoke(payload);
            String dimension = (String) type.getMethod("dimension").invoke(payload);
            BlockPos min = (BlockPos) type.getMethod("min").invoke(payload);
            BlockPos max = (BlockPos) type.getMethod("max").invoke(payload);
            return new ZoneBox(present, dimension, min, max);
        } catch (ReflectiveOperationException e) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 无法解析侦测器选区载荷 {}，已跳过", payload.getClass().getName());
            return null;
        }
    }

    private static volatile ZoneBox box = ZoneBox.NONE;

    private ObserverZoneClient() {
    }

    public static void init() {
        // 地毯附加包自己会注册同一个载荷类型；两边都注册会抛
        // "Packet type ... is already registered!"，所以有 fca 时交给它注册。
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("fdevo-carpet-addition")) {
            PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC);
        }
        ClientPlayNetworking.registerGlobalReceiver(RECEIVE_TYPE, (payload, context) ->
                context.client().execute(() -> {
                    ZoneBox parsed = toBox(payload);
                    if (parsed != null) {
                        box = parsed;
                    }
                }));
        LevelRenderEvents.BEFORE_GIZMOS.register(ObserverZoneClient::render);
    }

    private static void render(LevelRenderContext ctx) {
        ZoneBox current = box;
        if (!current.present || !FsaConfigs.OBSERVER_ZONE_BOX.getBooleanValue()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        // 别的维度里的选区不该画在当前世界。
        if (!mc.level.dimension().identifier().toString().equals(current.dimension)) {
            return;
        }
        var camera = ctx.levelState().cameraRenderState;
        if (camera == null || !camera.initialized) {
            return;
        }

        BlockPos min = current.min;
        BlockPos max = current.max;
        double sizeX = max.getX() - min.getX() + 1;
        double sizeY = max.getY() - min.getY() + 1;
        double sizeZ = max.getZ() - min.getZ() + 1;

        int color = 0xFF000000 | (FsaConfigs.OBSERVER_ZONE_COLOR.getIntegerValue() & 0x00FFFFFF);

        // 和 PortalLink 的方框同一套画法：半透明墙面 + 0.08 粗的立柱与上下边框。
        BoxMeshRenderer.render(ctx, min.getX(), min.getY(), min.getZ(), sizeX, sizeY, sizeZ, color, true);
    }

    /**
     * 仅供开发验收使用：直接把选区塞进客户端状态，等价于收到一次 fca 的 observer_zone 载荷。
     * 正常游戏里这条数据由服务端推过来，这里只是为了能在自动化里拍到方框。
     */
    public static void debugSetZone(String dimensionId, BlockPos minPos, BlockPos maxPos) {
        box = new ZoneBox(true, dimensionId, minPos, maxPos);
    }

    /** 仅供开发验收使用：清掉选区。 */
    public static void debugClearZone() {
        box = ZoneBox.NONE;
    }

    /** 与 fca 的 ObserverZonePayload 一一对应的载荷。 */
    private record ZoneBox(boolean present, String dimension, BlockPos min, BlockPos max)
            implements CustomPacketPayload {

        private static final ZoneBox NONE =
                new ZoneBox(false, "", BlockPos.ZERO, BlockPos.ZERO);

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * 配置页里改「侦测器选区工具」时调用：规则本身在服务端（fca 的 Carpet 规则），
     * 所以这里替玩家发一条 {@code /fca observerZoneWand <id>}。没进世界就只存配置，
     * 下次改的时候再同步；服务端没收下（没权限/命令不存在）会照常回一条错误提示。
     */
    public static void pushWand(String itemId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) {
            return;
        }
        String id = itemId == null ? "" : itemId.trim();
        if (id.isEmpty()) {
            ClientUiMessages.show("侦测器选区工具不能为空，仍用上一次的值");
            return;
        }
        // 只放行物品 id 里合法的字符，免得把命令拼坏。
        if (!id.matches("[a-z0-9_.:/-]+")) {
            ClientUiMessages.show("物品 id 只能有小写字母、数字、_ - . : /，例如 minecraft:diamond_pickaxe");
            return;
        }
        mc.getConnection().sendCommand("fca observerZoneWand " + id);
        ClientUiMessages.show("侦测器选区工具 -> " + id);
    }
}
