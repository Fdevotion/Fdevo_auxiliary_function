package com.fdevo.aux.fsa;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.util.Prediction;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * 服务端落地保护：主世界/末地放落地水并收回；地狱使用末影珍珠传送到脚下地面。
 * 客户端检测到高处摔落后发请求，服务端重新校验所有条件。
 */
public final class AutoWater {
    private static final Map<UUID, Long> LAST_REQUEST = new HashMap<>();
    private static final Map<UUID, Placement> PLACED = new HashMap<>();
    private static final Map<UUID, Long> LAST_PEARL = new HashMap<>();
    private static final long REQUEST_COOLDOWN = 5L;
    private static final long PEARL_COOLDOWN = 40L;
    /** 往下找落点最多扫多少格（高空摔落要提前放水，扫得太浅就永远赶不上）。 */
    private static final int SCAN_DEPTH = 48;
    /** 离落点地面多高就可以放水/传送：水提前放在落点上方，落地时正好泡进去。 */
    private static final double PLACE_WITHIN = 12.0;

    private AutoWater() {
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(AutoWater::tick);
    }

    /** 客户端请求入口；服务端会重新检查所有条件。 */
    public static void request(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        long now = level.getGameTime();
        UUID id = player.getUUID();
        Long last = LAST_REQUEST.get(id);
        if (last != null && now - last < REQUEST_COOLDOWN) {
            return;
        }
        LAST_REQUEST.put(id, now);

        if (player.isCreative() || player.isSpectator() || player.isFallFlying()
                || player.onGround() || player.isInWater() || player.isInLava()) {
            return;
        }
        if (player.fallDistance < 2.0F) {
            return;
        }

        if (level.dimension() == Level.NETHER) {
            tryEnderPearl(player, level, now, id);
        } else {
            tryWaterBucket(player, level, now, id);
        }
    }

    /** 地狱：消耗背包里的末影珍珠，传送到脚下地面，避开摔落伤害。 */
    private static void tryEnderPearl(ServerPlayer player, ServerLevel level, long now, UUID id) {
        Long last = LAST_PEARL.get(id);
        if (last != null && now - last < PEARL_COOLDOWN) {
            return;
        }
        BlockPos ground = findLanding(level, player.blockPosition());
        if (ground == null) {
            return;
        }
        BlockPos target = ground.above();
        double gap = player.getY() - (target.getY() + 1.0);
        if (!level.getBlockState(target).canBeReplaced()
                || !level.getBlockState(target.above()).canBeReplaced()
                || !level.getBlockState(ground).getFluidState().isEmpty()
                || gap < 0.0
                || gap > PLACE_WITHIN) {
            return;
        }
        int pearlSlot = findItem(player, Items.ENDER_PEARL);
        if (pearlSlot < 0) {
            return;
        }

        ItemStack pearls = player.getInventory().getItem(pearlSlot);
        pearls.shrink(1);
        player.getInventory().setChanged();
        player.teleportTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        player.getCooldowns().addCooldown(new ItemStack(Items.ENDER_PEARL), 20);
        LAST_PEARL.put(id, now);

        level.playSound(null, target, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0F, 1.0F);
        level.sendParticles(ParticleTypes.PORTAL,
                target.getX() + 0.5, target.getY() + 1.0, target.getZ() + 0.5,
                32, 0.5, 0.5, 0.5, 0.1);
    }

    private static void tryWaterBucket(ServerPlayer player, ServerLevel level, long now, UUID id) {
        if (PLACED.containsKey(id)) {
            return;
        }
        BlockPos ground = findLanding(level, player.blockPosition());
        if (ground == null) {
            return;
        }
        BlockPos place = ground.above();
        double gap = player.getY() - (place.getY() + 1.0);
        if (gap < 0.0 || gap > PLACE_WITHIN) {
            return;
        }
        BlockState state = level.getBlockState(place);
        if (!state.canBeReplaced() || !state.getFluidState().isEmpty()) {
            return;
        }

        int bucketSlot = findItem(player, Items.WATER_BUCKET);
        if (bucketSlot < 0) {
            return;
        }

        if (!level.setBlockAndUpdate(place, Blocks.WATER.defaultBlockState())) {
            return;
        }
        consumeBucket(player, bucketSlot);
        PLACED.put(id, new Placement(level, place, now));
        Fsa.LOGGER.info("[fsa] auto landing water at {} (feet y={}, gap={}, fall={})",
                place.toShortString(), String.format("%.2f", player.getY()),
                String.format("%.2f", gap), String.format("%.2f", player.fallDistance));
    }

    /**
     * 从脚下一格往下找第一个有碰撞的方块，也就是「会摔在上面」的那个方块。
     * 一路扫到 SCAN_DEPTH，路上遇到水/岩浆就当作已经安全落地（返回 null 不再处理）。
     */
    private static BlockPos findLanding(ServerLevel level, BlockPos feet) {
        for (int i = 1; i <= SCAN_DEPTH; i++) {
            BlockPos pos = feet.below(i);
            BlockState state = level.getBlockState(pos);
            if (!state.getFluidState().isEmpty()) {
                return null;
            }
            if (!state.getCollisionShape(level, pos, CollisionContext.empty()).isEmpty()) {
                return pos;
            }
        }
        return null;
    }

    private static int findItem(ServerPlayer player, net.minecraft.world.item.Item item) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(item)) {
                return i;
            }
        }
        return -1;
    }

    private static void consumeBucket(ServerPlayer player, int slot) {
        ItemStack stack = player.getInventory().getItem(slot);
        if (stack.getCount() <= 1) {
            player.getInventory().setItem(slot, new ItemStack(Items.BUCKET));
        } else {
            stack.shrink(1);
            give(player, new ItemStack(Items.BUCKET));
        }
    }

    private static void restoreBucket(ServerPlayer player) {
        if (findItem(player, Items.WATER_BUCKET) >= 0) {
            return;
        }
        int empty = findItem(player, Items.BUCKET);
        if (empty >= 0) {
            ItemStack stack = player.getInventory().getItem(empty);
            if (stack.getCount() <= 1) {
                player.getInventory().setItem(empty, new ItemStack(Items.WATER_BUCKET));
            } else {
                stack.shrink(1);
                give(player, new ItemStack(Items.WATER_BUCKET));
            }
        } else {
            give(player, new ItemStack(Items.WATER_BUCKET));
        }
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false, Prediction.SERVER_ONLY);
        }
    }

    private static void tick(MinecraftServer server) {
        if (PLACED.isEmpty()) {
            return;
        }
        long now = server.overworld().getGameTime();
        Iterator<Map.Entry<UUID, Placement>> iterator = PLACED.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Placement> entry = iterator.next();
            Placement placement = entry.getValue();
            if (now - placement.tick < 5) {
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                if (placement.level.getBlockState(placement.pos).is(Blocks.WATER)) {
                    placement.level.setBlockAndUpdate(placement.pos, Blocks.AIR.defaultBlockState());
                }
                iterator.remove();
                continue;
            }
            boolean landed = player.onGround() || player.isInWater() || player.isInLava();
            if (!landed && now - placement.tick < 200) {
                continue;
            }
            if (placement.level.getBlockState(placement.pos).is(Blocks.WATER)) {
                placement.level.setBlockAndUpdate(placement.pos, Blocks.AIR.defaultBlockState());
            }
            restoreBucket(player);
            iterator.remove();
        }
    }

    private record Placement(ServerLevel level, BlockPos pos, long tick) {
    }
}
