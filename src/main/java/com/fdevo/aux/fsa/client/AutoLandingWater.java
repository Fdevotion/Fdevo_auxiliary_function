package com.fdevo.aux.fsa.client;

import com.fdevo.aux.fsa.FsaNet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/** 客户端检测高处摔落，向服务端请求落地保护；服务端负责校验和放置/传送。 */
public final class AutoLandingWater {
    private static int cooldown;

    private AutoLandingWater() {
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(AutoLandingWater::tick);
    }

    public static void tick(Minecraft mc) {
        if (cooldown > 0) {
            cooldown--;
        }
        if (!FsaConfigs.AUTO_LANDING_WATER.getBooleanValue()) {
            return;
        }
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gui == null || mc.gui.screen() != null) {
            return;
        }
        if (cooldown > 0 || player.isCreative() || player.isSpectator() || player.isFallFlying()
                || player.onGround() || player.isInWater() || player.isInLava()) {
            return;
        }
        // 客户端 fallDistance 不一定被及时更新，用竖直速度当主判据，fallDistance 只做兜底。
        double vertical = player.getDeltaMovement().y;
        boolean falling = vertical <= -0.42D || player.fallDistance >= 1.5F;
        if (!falling) {
            return;
        }
        boolean nether = mc.level.dimension() == Level.NETHER;
        if (!hasItem(player, nether ? Items.ENDER_PEARL : Items.WATER_BUCKET)) {
            return;
        }
        if (!ClientPlayNetworking.canSend(FsaNet.TYPE)) {
            return;
        }
        cooldown = 4;
        FsaClientNet.sendAutoWater();
    }

    private static boolean hasItem(LocalPlayer player, Item item) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(item)) {
                return true;
            }
        }
        return false;
    }
}
