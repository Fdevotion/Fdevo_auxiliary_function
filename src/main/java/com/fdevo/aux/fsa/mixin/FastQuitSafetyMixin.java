package com.fdevo.aux.fsa.mixin;

import com.fdevo.aux.client.FastQuitManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 快速退出的两处兜底：退出游戏前、崩溃前都要先把后台保存等完，别让存档写一半。 */
@Mixin(Minecraft.class)
public abstract class FastQuitSafetyMixin {

    @Inject(method = "exitWorldAndClose", at = @At("HEAD"))
    private void fdevo_aux$waitBeforeClosing(CallbackInfo ci) {
        FastQuitManager.waitAll();
    }

    @Inject(method = "crash", at = @At("HEAD"))
    private static void fdevo_aux$waitBeforeCrash(Minecraft minecraft, java.io.File file,
                                                  net.minecraft.CrashReport report, int exitCode,
                                                  CallbackInfo ci) {
        FastQuitManager.waitAll();
    }
}
