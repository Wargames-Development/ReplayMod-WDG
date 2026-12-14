package com.replaymod.replay;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.ModContainer;
import cpw.mods.fml.common.event.FMLMissingMappingsEvent;
import cpw.mods.fml.common.event.FMLMissingMappingsEvent.MissingMapping;
import cpw.mods.fml.common.network.handshake.FMLHandshakeMessage;
import cpw.mods.fml.common.registry.GameRegistry;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Installed only on the embedded playback handshake channel. */
public final class ReplayModListHandler extends ChannelInboundHandlerAdapter {
    private static final int MAX_MISSING_ITEMS = 16;
    private static final ThreadLocal<Boolean> REPLAY_REGISTRY = new ThreadLocal<>();

    public static void handleMissingMappings(FMLMissingMappingsEvent event) {
        if (!Boolean.TRUE.equals(REPLAY_REGISTRY.get())) return;
        List<MissingMapping> mappings = event.getAll();
        if (mappings.size() > MAX_MISSING_ITEMS) return;
        for (MissingMapping mapping : mappings) {
            // Forge reserves 0..4095 for blocks and their ItemBlocks.
            if (mapping.type != GameRegistry.Type.ITEM || mapping.id < 4096
                    || mapping.name.startsWith("minecraft:")
                    || mapping.getAction() != FMLMissingMappingsEvent.Action.DEFAULT) continue;
            // Forge will reserve this ID. Other mods can still supply an explicit remap.
            mapping.ignore();
            ReplayModReplay.LOGGER.warn("Replay item {} (ID {}) is unavailable", mapping.name, mapping.id);
        }
    }
    private static final Pattern BUILD = Pattern.compile("_X[0-9]+$");

    static boolean differsOnlyByBuild(String recorded, String installed) {
        if (recorded == null || installed == null || recorded.equals(installed)) return false;
        int suffix = recorded.lastIndexOf("_X");
        return suffix > 0 && installed.lastIndexOf("_X") == suffix
                && recorded.regionMatches(0, installed, 0, suffix)
                && BUILD.matcher(recorded).find() && BUILD.matcher(installed).find();
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        if (msg instanceof FMLHandshakeMessage.ModList) {
            Map<String, ModContainer> mods = Loader.instance().getIndexedModList();
            for (Map.Entry<String, String> entry : ((FMLHandshakeMessage.ModList) msg).modList().entrySet()) {
                ModContainer mod = mods.get(entry.getKey());
                if (mod != null && differsOnlyByBuild(entry.getValue(), mod.getVersion())) {
                    ReplayModReplay.LOGGER.info("Replay using {} {} for recorded build {}",
                            entry.getKey(), mod.getVersion(), entry.getValue());
                    entry.setValue(mod.getVersion());
                }
            }
        }
        if (msg instanceof FMLHandshakeMessage.ModIdData) {
            // Forge dispatches missing mappings synchronously inside this handshake step.
            REPLAY_REGISTRY.set(true);
            try {
                ctx.fireChannelRead(msg);
            } finally {
                REPLAY_REGISTRY.remove();
            }
        } else {
            ctx.fireChannelRead(msg);
        }
    }
}
