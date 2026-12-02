package com.fdevo.aux.fsa;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

/**
 * 移植部分的公共服务端接线：网络包、服务端处理器、加入同步、命令。
 *
 * <p>由 {@link com.fdevo.aux.FdevoAux#onInitialize()} 调用。
 */
public final class FsaEntry {

    private FsaEntry() {
    }

    public static void init() {
        FsaNet.registerPayloads();
        FsaServer.init();

        ServerPlayNetworking.registerGlobalReceiver(FsaNet.TYPE, (payload, context) ->
                context.server().execute(() -> FsaServer.handle(context.player(), payload.json())));

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                server.execute(() -> FsaServer.sendSync(handler.player, null)));

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                registerCommands(dispatcher));

        Fsa.LOGGER.info("[fdevo_aux] 移植的生存助手功能已在服务端接线完成");
    }

    private static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("fdevo")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .then(Commands.literal("status").executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal(
                            "[Fdevo] 配置目录：" + Fsa.configDir()), false);
                    return 1;
                }))
                .then(Commands.literal("landing").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    AutoWater.request(player);
                    context.getSource().sendSuccess(() ->
                            Component.literal("[Fdevo] 已按当前落点执行一次落地保护检查"), false);
                    return 1;
                })));
    }
}
