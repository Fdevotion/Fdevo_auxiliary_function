package com.fdevo.aux.fsa.mixin;

import com.fdevo.aux.config.FdevoConfig;
import net.minecraft.server.packs.repository.PackCompatibility;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 忽略资源包/数据包的版本兼容性警告。
 *
 * <p>原版会把「为旧版本做的资源包」标成不兼容（红色感叹号 + 确认弹窗），
 * 打开这个优化后 {@link PackCompatibility#isCompatible()} 一律返回 true。</p>
 *
 * <p>移植自 NoPackCompatCheck 0.1.1（同一个 {@code PackCompatibility.isCompatible} 注入点），
 * 只是这里挂了配置开关，默认关闭。</p>
 */
@Mixin(PackCompatibility.class)
public abstract class PackCompatibilityMixin {

    @Inject(method = "isCompatible", at = @At("HEAD"), cancellable = true)
    private void fdevo_aux$ignoreIncompatible(CallbackInfoReturnable<Boolean> cir) {
        if (FdevoConfig.get().ignorePackCompatibility) {
            cir.setReturnValue(true);
        }
    }
}
