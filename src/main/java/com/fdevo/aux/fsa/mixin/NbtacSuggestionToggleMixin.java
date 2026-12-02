package com.fdevo.aux.fsa.mixin;

import com.fdevo.aux.fsa.client.FsaConfigs;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/**
 * 优化页的 NBT 自动补全开关。
 *
 * <p>NBT Autocomplete 以嵌套模组形式内置；这里只拦截它的 NBT 建议入口，
 * 关闭时返回空建议，不影响原版指令补全本身。</p>
 */
@Pseudo
@Mixin(targets = "net.mt1006.nbtac.autocomplete.SuggestionManager")
public abstract class NbtacSuggestionToggleMixin {
    @Inject(
            method = "get(Ljava/lang/String;Ljava/lang/String;Lcom/mojang/brigadier/suggestion/SuggestionsBuilder;Z)Ljava/util/concurrent/CompletableFuture;",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void fsa$toggleNbtAutocomplete(
            String input,
            String typeName,
            SuggestionsBuilder builder,
            boolean isNbtPath,
            CallbackInfoReturnable<CompletableFuture<Suggestions>> cir
    ) {
        if (!FsaConfigs.NBT_AUTOCOMPLETE.getBooleanValue()) {
            cir.setReturnValue(Suggestions.empty());
        }
    }
}
