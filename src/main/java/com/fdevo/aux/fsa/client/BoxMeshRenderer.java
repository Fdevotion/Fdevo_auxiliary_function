package com.fdevo.aux.fsa.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;

/**
 * 范围方框的渲染器：半透明墙面 + 粗描边（四个立柱 + 上下边框），照着 PortalLink 的
 * {@code RangeMeshRenderer} 的做法写的（顶点、法线、亮度、双面四边形都一样）。
 *
 * <p>坐标全部直接给世界坐标，内部减去相机位置 —— 和参考实现一致，调用方不用自己 pushPose。</p>
 */
public final class BoxMeshRenderer {

    /** 不受光照影响（和参考实现一样固定满亮度）。 */
    private static final int FULL_BRIGHT = 0xF000F0;

    /**
     * 描边半宽（格）。参考实现是 0.08（0.16 格粗），在实际观感里像一圈粗红条；
     * 这里压到 0.02，看起来就是一条细线。
     */
    private static final double EDGE = 0.02D;

    /** 顶/底边框相对方块边界的上下偏移，避免和墙面 z-fighting。 */
    private static final double RIM_INSET = 0.02D;

    /** 墙面默认不透明度（0..255），和参考实现的 zoneWallAlpha 一致。 */
    public static final int DEFAULT_WALL_ALPHA = 90;

    /** 描边默认不透明度（0..255）。 */
    public static final int DEFAULT_EDGE_ALPHA = 255;

    private static boolean logged;

    private BoxMeshRenderer() {
    }

    /** ARGB 里只保留 RGB，再套上指定透明度。 */
    public static int withAlpha(int rgb, int alpha) {
        return (rgb & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    private static Vec3 camera(LevelRenderContext ctx) {
        try {
            return ctx.levelState().cameraRenderState.pos;
        } catch (RuntimeException e) {
            return Minecraft.getInstance().gameRenderer.mainCamera().position();
        }
    }

    /**
     * 画一个方框。
     *
     * @param rgb        颜色（只用低 24 位）
     * @param drawWalls  是否画半透明墙面（区块特别多时可以关掉省性能）
     */
    public static void render(LevelRenderContext ctx, double minX, double minY, double minZ,
                              double sizeX, double sizeY, double sizeZ,
                              int rgb, boolean drawWalls) {
        if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
            return;
        }
        Vec3 cam = camera(ctx);
        double x0 = minX - cam.x;
        double x1 = minX + sizeX - cam.x;
        double z0 = minZ - cam.z;
        double z1 = minZ + sizeZ - cam.z;
        double yDown = minY - cam.y;
        double yUp = minY + sizeY - cam.y;

        int wallArgb = withAlpha(rgb, DEFAULT_WALL_ALPHA);
        int edgeArgb = withAlpha(rgb, DEFAULT_EDGE_ALPHA);

        SubmitNodeCollector collector = ctx.submitNodeCollector();
        PoseStack pose = ctx.poseStack();
        try {
            if (drawWalls) {
                collector.submitCustomGeometry(pose, RenderTypes.debugFilledBox(), (p, buffer) -> {
                    wallQuad(buffer, p, wallArgb, x0, z0, x1, z0, yDown, yUp);
                    wallQuad(buffer, p, wallArgb, x1, z0, x1, z1, yDown, yUp);
                    wallQuad(buffer, p, wallArgb, x1, z1, x0, z1, yDown, yUp);
                    wallQuad(buffer, p, wallArgb, x0, z1, x0, z0, yDown, yUp);
                    // 顶面：从上方俯视时能看出范围，不然只是四面墙 + 一圈描边，像没盖子的桶
                    topQuad(buffer, p, wallArgb, x0, z0, x1, z1, yUp);
                });
            }
            collector.submitCustomGeometry(pose, RenderTypes.debugFilledBox(), (p, buffer) -> {
                // 四个立柱
                postXZ(buffer, p, edgeArgb, x0, z0, yDown, yUp);
                postXZ(buffer, p, edgeArgb, x1, z0, yDown, yUp);
                postXZ(buffer, p, edgeArgb, x1, z1, yDown, yUp);
                postXZ(buffer, p, edgeArgb, x0, z1, yDown, yUp);
                // 底面边框
                rimX(buffer, p, edgeArgb, x0, x1, z0, yDown);
                rimX(buffer, p, edgeArgb, x0, x1, z1, yDown);
                rimZ(buffer, p, edgeArgb, z0, z1, x0, yDown);
                rimZ(buffer, p, edgeArgb, z0, z1, x1, yDown);
                // 顶面边框
                rimX(buffer, p, edgeArgb, x0, x1, z0, yUp);
                rimX(buffer, p, edgeArgb, x0, x1, z1, yUp);
                rimZ(buffer, p, edgeArgb, z0, z1, x0, yUp);
                rimZ(buffer, p, edgeArgb, z0, z1, x1, yUp);
            });
        } catch (RuntimeException e) {
            // 渲染线程上抛异常会把客户端搞崩，这里只吞掉（参考实现也是这么处理的）。
            if (!logged) {
                logged = true;
                com.fdevo.aux.fsa.Fsa.LOGGER.warn("[fdevo_aux] 方框绘制失败", e);
            }
        }
    }

    /** 平面（MiniHUD 风格）的默认不透明度。 */
    public static final int DEFAULT_FLAT_ALPHA = 60;

    /**
     * 画一块水平半透明平面 + 一圈细网格线（MiniHUD 的区块范围就是这么画的）。
     *
     * @param y 平面所在的绝对 Y（会减去相机高度）
     */
    public static void renderFlat(LevelRenderContext ctx, double minX, double minZ,
                                  double sizeX, double sizeZ, double y, int rgb, boolean grid) {
        if (sizeX <= 0 || sizeZ <= 0) {
            return;
        }
        Vec3 cam = camera(ctx);
        double x0 = minX - cam.x;
        double x1 = minX + sizeX - cam.x;
        double z0 = minZ - cam.z;
        double z1 = minZ + sizeZ - cam.z;
        double yy = y - cam.y;

        int flatArgb = withAlpha(rgb, DEFAULT_FLAT_ALPHA);
        int edgeArgb = withAlpha(rgb, 200);

        SubmitNodeCollector collector = ctx.submitNodeCollector();
        PoseStack pose = ctx.poseStack();
        try {
            collector.submitCustomGeometry(pose, RenderTypes.debugFilledBox(), (p, buffer) ->
                    topQuad(buffer, p, flatArgb, x0, z0, x1, z1, yy));
            if (grid) {
                collector.submitCustomGeometry(pose, RenderTypes.debugFilledBox(), (p, buffer) -> {
                    rimX(buffer, p, edgeArgb, x0, x1, z0, yy);
                    rimX(buffer, p, edgeArgb, x0, x1, z1, yy);
                    rimZ(buffer, p, edgeArgb, z0, z1, x0, yy);
                    rimZ(buffer, p, edgeArgb, z0, z1, x1, yy);
                });
            }
        } catch (RuntimeException e) {
            if (!logged) {
                logged = true;
                com.fdevo.aux.fsa.Fsa.LOGGER.warn("[fdevo_aux] 平面绘制失败", e);
            }
        }
    }

    /** 面的位掩码：只画该画的那些面（相邻区块之间共享的面省掉）。 */
    public static final int FACE_NORTH = 1;
    public static final int FACE_SOUTH = 2;
    public static final int FACE_EAST = 4;
    public static final int FACE_WEST = 8;
    public static final int FACE_TOP = 16;

    /** 竖直立柱的位置：1=(x0,z0) 2=(x1,z0) 4=(x1,z1) 8=(x0,z1)。 */
    public static final int CORNER_X0_Z0 = 1;
    public static final int CORNER_X1_Z0 = 2;
    public static final int CORNER_X1_Z1 = 4;
    public static final int CORNER_X0_Z1 = 8;

    /**
     * 画一个 16×sizeY×16 的柱子的**部分面**（相邻区块连成一片时，只画露在外面的那几面）。
     *
     * @param faceMask   要画的面（{@link #FACE_NORTH} 等按位或）
     * @param cornerMask 要画的竖直立柱（{@link #CORNER_X0_Z0} 等按位或）
     */
    public static void renderFaces(LevelRenderContext ctx, double minX, double minY, double minZ,
                                   double sizeY, int rgb, int faceMask, int cornerMask) {
        if (sizeY <= 0 || faceMask == 0) {
            return;
        }
        Vec3 cam = camera(ctx);
        double x0 = minX - cam.x;
        double x1 = x0 + 16.0;
        double z0 = minZ - cam.z;
        double z1 = z0 + 16.0;
        double yDown = minY - cam.y;
        double yUp = minY + sizeY - cam.y;

        int wallArgb = withAlpha(rgb, DEFAULT_WALL_ALPHA);
        int edgeArgb = withAlpha(rgb, DEFAULT_EDGE_ALPHA);

        SubmitNodeCollector collector = ctx.submitNodeCollector();
        PoseStack pose = ctx.poseStack();
        try {
            collector.submitCustomGeometry(pose, RenderTypes.debugFilledBox(), (p, buffer) -> {
                if ((faceMask & FACE_NORTH) != 0) {
                    wallQuad(buffer, p, wallArgb, x0, z0, x1, z0, yDown, yUp);
                }
                if ((faceMask & FACE_SOUTH) != 0) {
                    wallQuad(buffer, p, wallArgb, x1, z1, x0, z1, yDown, yUp);
                }
                if ((faceMask & FACE_EAST) != 0) {
                    wallQuad(buffer, p, wallArgb, x1, z0, x1, z1, yDown, yUp);
                }
                if ((faceMask & FACE_WEST) != 0) {
                    wallQuad(buffer, p, wallArgb, x0, z1, x0, z0, yDown, yUp);
                }
                if ((faceMask & FACE_TOP) != 0) {
                    topQuad(buffer, p, wallArgb, x0, z0, x1, z1, yUp);
                }
            });
            collector.submitCustomGeometry(pose, RenderTypes.debugFilledBox(), (p, buffer) -> {
                if ((faceMask & FACE_NORTH) != 0) {
                    rimX(buffer, p, edgeArgb, x0, x1, z0, yDown);
                    rimX(buffer, p, edgeArgb, x0, x1, z0, yUp);
                }
                if ((faceMask & FACE_SOUTH) != 0) {
                    rimX(buffer, p, edgeArgb, x0, x1, z1, yDown);
                    rimX(buffer, p, edgeArgb, x0, x1, z1, yUp);
                }
                if ((faceMask & FACE_EAST) != 0) {
                    rimZ(buffer, p, edgeArgb, z0, z1, x1, yDown);
                    rimZ(buffer, p, edgeArgb, z0, z1, x1, yUp);
                }
                if ((faceMask & FACE_WEST) != 0) {
                    rimZ(buffer, p, edgeArgb, z0, z1, x0, yDown);
                    rimZ(buffer, p, edgeArgb, z0, z1, x0, yUp);
                }
                if ((cornerMask & CORNER_X0_Z0) != 0) {
                    postXZ(buffer, p, edgeArgb, x0, z0, yDown, yUp);
                }
                if ((cornerMask & CORNER_X1_Z0) != 0) {
                    postXZ(buffer, p, edgeArgb, x1, z0, yDown, yUp);
                }
                if ((cornerMask & CORNER_X1_Z1) != 0) {
                    postXZ(buffer, p, edgeArgb, x1, z1, yDown, yUp);
                }
                if ((cornerMask & CORNER_X0_Z1) != 0) {
                    postXZ(buffer, p, edgeArgb, x0, z1, yDown, yUp);
                }
            });
        } catch (RuntimeException e) {
            if (!logged) {
                logged = true;
                com.fdevo.aux.fsa.Fsa.LOGGER.warn("[fdevo_aux] 区块范围绘制失败", e);
            }
        }
    }

    /**
     * 墙面只画一层。参考实现是正反两面都画（quadBothSides），但那样 4 面墙叠在一起
     * 半透明会累加成实心色块，看着像个实心盒子；这里单面 + 120 透明度更接近「玻璃盒子」的观感。
     * 边条（立柱/上下边框）仍然双面，保证任何角度都看得见。
     */
    private static void wallQuad(VertexConsumer buffer, PoseStack.Pose pose, int argb,
                                 double ax, double az, double bx, double bz, double yDown, double yUp) {
        quad(buffer, pose, argb,
                ax, yDown, az, bx, yDown, bz, bx, yUp, bz, ax, yUp, az);
    }

    /** 顶面（水平四边形，双面）。 */
    private static void topQuad(VertexConsumer buffer, PoseStack.Pose pose, int argb,
                                double x0, double z0, double x1, double z1, double y) {
        quadBothSides(buffer, pose, argb,
                x0, y, z0, x1, y, z0, x1, y, z1, x0, y, z1);
    }

    private static void postXZ(VertexConsumer buffer, PoseStack.Pose pose, int argb,
                               double x, double z, double yDown, double yUp) {
        quadBothSides(buffer, pose, argb,
                x - EDGE, yDown, z, x + EDGE, yDown, z, x + EDGE, yUp, z, x - EDGE, yUp, z);
        quadBothSides(buffer, pose, argb,
                x, yDown, z - EDGE, x, yDown, z + EDGE, x, yUp, z + EDGE, x, yUp, z - EDGE);
    }

    private static void rimX(VertexConsumer buffer, PoseStack.Pose pose, int argb,
                             double x0, double x1, double z, double y) {
        double yy = y + (y > 0.0D ? -RIM_INSET : RIM_INSET);
        quadBothSides(buffer, pose, argb,
                x0, yy, z - EDGE, x1, yy, z - EDGE, x1, yy, z + EDGE, x0, yy, z + EDGE);
    }

    private static void rimZ(VertexConsumer buffer, PoseStack.Pose pose, int argb,
                             double z0, double z1, double x, double y) {
        double yy = y + (y > 0.0D ? -RIM_INSET : RIM_INSET);
        quadBothSides(buffer, pose, argb,
                x - EDGE, yy, z0, x + EDGE, yy, z0, x + EDGE, yy, z1, x - EDGE, yy, z1);
    }

    private static void quadBothSides(VertexConsumer buffer, PoseStack.Pose pose, int argb,
                                      double ax, double ay, double az,
                                      double bx, double by, double bz,
                                      double cx, double cy, double cz,
                                      double dx, double dy, double dz) {
        quad(buffer, pose, argb, ax, ay, az, bx, by, bz, cx, cy, cz, dx, dy, dz);
        quad(buffer, pose, argb, dx, dy, dz, cx, cy, cz, bx, by, bz, ax, ay, az);
    }

    private static void quad(VertexConsumer buffer, PoseStack.Pose pose, int argb,
                             double ax, double ay, double az,
                             double bx, double by, double bz,
                             double cx, double cy, double cz,
                             double dx, double dy, double dz) {
        vertex(buffer, pose, argb, ax, ay, az);
        vertex(buffer, pose, argb, bx, by, bz);
        vertex(buffer, pose, argb, cx, cy, cz);
        vertex(buffer, pose, argb, dx, dy, dz);
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, int argb,
                               double x, double y, double z) {
        buffer.addVertex(pose, (float) x, (float) y, (float) z)
                .setColor(argb)
                .setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(pose, 0.0F, 1.0F, 0.0F);
    }
}
