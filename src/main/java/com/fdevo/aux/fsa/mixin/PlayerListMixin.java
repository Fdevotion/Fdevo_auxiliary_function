package com.fdevo.aux.fsa.mixin;

import com.fdevo.aux.fsa.ChatConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** 服务端统一替换加入/退出/死亡聊天消息。 */
@Mixin(PlayerList.class)
public class PlayerListMixin {
    @ModifyVariable(
            method = "broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Ljava/util/function/Function;Z)V",
            at = @At("HEAD"),
            argsOnly = true)
    private Component fsa$customChat(Component message) {
        return ChatConfig.apply(message);
    }
}
