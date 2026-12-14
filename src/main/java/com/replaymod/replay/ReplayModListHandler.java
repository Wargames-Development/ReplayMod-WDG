package com.replaymod.replay;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.ModContainer;
import cpw.mods.fml.common.network.handshake.FMLHandshakeMessage;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;

import java.util.Map;
import java.util.regex.Pattern;

/** Adapt WDG build counters in memory before Forge checks a recorded mod list. */
public final class ReplayModListHandler extends ChannelInboundHandlerAdapter {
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
        ctx.fireChannelRead(msg);
    }
}
