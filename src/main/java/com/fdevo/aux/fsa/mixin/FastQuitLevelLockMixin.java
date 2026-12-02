package com.fdevo.aux.fsa.mixin;

import com.fdevo.aux.client.FastQuitManager;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 打开存档前先等后台保存结束：否则同一个存档会被判定成「被占用」。
 * 只在客户端线程上等（服务器线程自己要拿锁，等自己会死锁）。
 */
@Mixin(LevelStorageSource.LevelStorageAccess.class)
public abstract class FastQuitLevelLockMixin {

    @Inject(method = "checkLock", at = @At("HEAD"))
    private void fdevo_aux$waitForBackgroundSave(CallbackInfo ci) {
        if (Thread.currentThread() == net.minecraft.client.Minecraft.getInstance().getRunningThread()) {
            FastQuitManager.waitForLevel(((LevelStorageSource.LevelStorageAccess) (Object) this).getLevelId());
        }
    }
}
