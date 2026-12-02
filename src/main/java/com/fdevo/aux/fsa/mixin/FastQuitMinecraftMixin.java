package com.fdevo.aux.fsa.mixin;

import com.fdevo.aux.client.FastQuitManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.server.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 快速退出：把 {@code Minecraft.disconnect} 里「等服务器关完」的
 * {@code while (!server.isShutdown()) { pumpEvents(); renderFrame(false); }}
 * 变成「立刻认为已经关完」，于是客户端直接回标题界面，世界在后台线程里继续保存。
 *
 * <p>这段循环在 26.3 的字节码里就是 {@code IntegratedServer.isShutdown()} 的调用点。</p>
 */
@Mixin(Minecraft.class)
public abstract class FastQuitMinecraftMixin {

    @Redirect(
            method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/server/IntegratedServer;isShutdown()Z"))
    private boolean fdevo_aux$skipSaveWait(IntegratedServer server) {
        if (server != null && FastQuitManager.isEnabled()) {
            FastQuitManager.onServerDetached(server);
            return true; // 别再阻塞渲染线程
        }
        return server != null && server.isShutdown();
    }
}
