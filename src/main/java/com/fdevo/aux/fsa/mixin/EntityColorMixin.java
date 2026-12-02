package com.fdevo.aux.fsa.mixin;

import com.fdevo.aux.fsa.client.PlayerHighlight;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityColorMixin {
    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
    private void fsa$getTeamColor(CallbackInfoReturnable<Integer> cir) {
        Entity self = (Entity) (Object) this;
        if (self instanceof Player player) {
            int color = PlayerHighlight.colorFor(player);
            if (color != 0) {
                cir.setReturnValue(color);
                cir.cancel();
            }
        }
    }
}
