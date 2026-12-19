package com.replaymod.recording.handler;

import com.replaymod.core.utils.Restrictions;
import cpw.mods.fml.common.network.internal.FMLProxyPacket;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import net.minecraft.network.play.server.S01PacketJoinGame;
import net.minecraft.network.play.server.S3FPacketCustomPayload;

import java.util.ArrayList;
import java.util.List;

/** Only keep Forge's registry negotiation and server replay rules for later starts. */
final class ServerHandshake extends ChannelInboundHandlerAdapter {
    private final List<S3FPacketCustomPayload> login = new ArrayList<>();
    private S3FPacketCustomPayload restrictions;
    private boolean joined;

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object message) throws Exception {
        if (message instanceof S01PacketJoinGame) joined = true;
        if (message instanceof FMLProxyPacket || message instanceof S3FPacketCustomPayload) {
            FMLProxyPacket proxy = message instanceof FMLProxyPacket ? (FMLProxyPacket) message : null;
            String name = proxy != null ? proxy.channel() : ((S3FPacketCustomPayload) message).func_149169_c();
            boolean rule = Restrictions.PLUGIN_CHANNEL.equals(name);
            if (rule || (!joined && ("REGISTER".equals(name) || "FML|HS".equals(name)))) {
                byte[] bytes;
                if (proxy != null) {
                    bytes = new byte[proxy.payload().readableBytes()];
                    proxy.payload().getBytes(proxy.payload().readerIndex(), bytes);
                } else {
                    bytes = ((S3FPacketCustomPayload) message).func_149168_d().clone();
                }
                synchronized (this) {
                    S3FPacketCustomPayload packet = new S3FPacketCustomPayload(name, bytes);
                    if (rule) restrictions = packet;
                    else login.add(packet);
                }
            }
        }
        super.channelRead(ctx, message);
    }

    synchronized List<S3FPacketCustomPayload> packets() {
        List<S3FPacketCustomPayload> result = new ArrayList<>(login);
        if (restrictions != null) result.add(restrictions);
        return result;
    }
}
