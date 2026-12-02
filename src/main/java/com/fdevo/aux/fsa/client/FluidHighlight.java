package com.fdevo.aux.fsa.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.Shapes;

import java.util.ArrayList;
import java.util.List;

/**
 * 高亮附近的水/岩浆源方块。
 *
 * <p>扫描结果每 10 tick 刷新一次，渲染时只画已缓存的源方块，避免每帧遍历大片区域。
 * 只处理 source 状态的流体，流动水/流动岩浆不会高亮。</p>
 */
public final class FluidHighlight {
    private static final int RADIUS = 16;
    private static final int VERTICAL_RADIUS = 16;
    private static final int REFRESH_TICKS = 20;

    private static final int WATER_COLOR = 0xFF55CCFF;
    private static final int LAVA_COLOR = 0xFFFF8A33;
    private static final int OTHER_COLOR = 0xFF66FF99;

    private static final List<BlockPos> SOURCES = new ArrayList<>();
    private static int refreshTimer;

    private FluidHighlight() {
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(FluidHighlight::tick);
        LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN.register(FluidHighlight::render);
    }

    /** 配置或玩家位置变化后立即重扫一次。 */
    public static void refreshNow() {
        refreshTimer = 0;
        refresh(Minecraft.getInstance());
    }

    private static void tick(Minecraft mc) {
        if (++refreshTimer < REFRESH_TICKS) {
            return;
        }
        refreshTimer = 0;
        refresh(mc);
    }

    private static void refresh(Minecraft mc) {
        SOURCES.clear();
        if (!FsaConfigs.HIGHLIGHT_FLUID_SOURCES.getBooleanValue()
                || mc.level == null || mc.player == null) {
            return;
        }

        BlockPos center = mc.player.blockPosition();
        int centerX = center.getX();
        int centerY = center.getY();
        int centerZ = center.getZ();
        int minY = Math.max(mc.level.getMinY(), centerY - VERTICAL_RADIUS);
        int maxY = Math.min(mc.level.getMaxY(), centerY + VERTICAL_RADIUS);
        int minChunkX = (centerX - RADIUS) >> 4;
        int maxChunkX = (centerX + RADIUS) >> 4;
        int minChunkZ = (centerZ - RADIUS) >> 4;
        int maxChunkZ = (centerZ + RADIUS) >> 4;
        int minSectionY = mc.level.getMinSectionY();

        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                if (!mc.level.hasChunk(chunkX, chunkZ)) {
                    continue;
                }
                var chunk = mc.level.getChunk(chunkX, chunkZ);
                var sections = chunk.getSections();

                for (int sectionIndex = 0; sectionIndex < sections.length; sectionIndex++) {
                    var section = sections[sectionIndex];
                    if (section == null || section.hasOnlyAir() || !section.hasFluid()) {
                        continue;
                    }

                    int sectionY = (minSectionY + sectionIndex) << 4;
                    int yStart = Math.max(0, minY - sectionY);
                    int yEnd = Math.min(15, maxY - sectionY);
                    if (yStart > yEnd) {
                        continue;
                    }

                    for (int localY = yStart; localY <= yEnd; localY++) {
                        int worldY = sectionY + localY;
                        for (int localZ = 0; localZ < 16; localZ++) {
                            int worldZ = (chunkZ << 4) + localZ;
                            if (Math.abs(worldZ - centerZ) > RADIUS) {
                                continue;
                            }
                            for (int localX = 0; localX < 16; localX++) {
                                int worldX = (chunkX << 4) + localX;
                                if (Math.abs(worldX - centerX) > RADIUS) {
                                    continue;
                                }

                                FluidState fluid = section.getFluidState(localX, localY, localZ);
                                if (fluid.isEmpty() || !fluid.isSource()) {
                                    continue;
                                }
                                if (!fluid.is(FluidTags.WATER) && !fluid.is(FluidTags.LAVA)) {
                                    continue;
                                }
                                int dx = worldX - centerX;
                                int dy = worldY - centerY;
                                int dz = worldZ - centerZ;
                                if (dx * dx + dy * dy + dz * dz > RADIUS * RADIUS) {
                                    continue;
                                }
                                SOURCES.add(new BlockPos(worldX, worldY, worldZ));
                            }
                        }
                    }
                }
            }
        }
    }

    private static void render(LevelRenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        if (SOURCES.isEmpty() || !FsaConfigs.HIGHLIGHT_FLUID_SOURCES.getBooleanValue()
                || mc.level == null || mc.player == null) {
            return;
        }

        var camera = ctx.levelState().cameraRenderState;
        if (camera == null || !camera.initialized) {
            return;
        }

        var frustum = camera.isFrustumCaptured ? camera.cullFrustum : null;
        var pose = ctx.poseStack();
        var collector = ctx.submitNodeCollector();
        var cameraPos = camera.pos;

        for (BlockPos pos : SOURCES) {
            if (!mc.level.isLoaded(pos)) {
                continue;
            }
            if (frustum != null && !frustum.pointInFrustum(
                    pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)) {
                continue;
            }
            FluidState fluid = mc.level.getFluidState(pos);
            if (fluid.isEmpty() || !fluid.isSource()) {
                continue;
            }

            int color;
            if (fluid.is(FluidTags.WATER)) {
                color = WATER_COLOR;
            } else if (fluid.is(FluidTags.LAVA)) {
                color = LAVA_COLOR;
            } else {
                color = OTHER_COLOR;
            }

            pose.pushPose();
            pose.translate(pos.getX() - cameraPos.x,
                    pos.getY() - cameraPos.y,
                    pos.getZ() - cameraPos.z);
            collector.submitShapeOutline(pose, Shapes.block(), RenderTypes.linesTranslucent(),
                    color, 1.5F, false);
            pose.popPose();
        }
    }
}
