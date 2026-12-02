package com.fdevo.aux.fsa.mixin;

import com.fdevo.aux.client.FastQuitManager;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 后台保存结束时收尾：移出队列 + 弹 toast。 */
@Mixin(MinecraftServer.class)
public abstract class FastQuitServerMixin {

    @Inject(method = "onServerExit", at = @At("RETURN"))
    private void fdevo_aux$onServerExit(CallbackInfo ci) {
        FastQuitManager.onServerExit((MinecraftServer) (Object) this);
    }
}
