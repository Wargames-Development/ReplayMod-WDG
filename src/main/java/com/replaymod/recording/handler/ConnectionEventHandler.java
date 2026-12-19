package com.replaymod.recording.handler;

import com.replaymod.core.ReplayMod;
import com.replaymod.core.utils.ModCompat;
import com.replaymod.core.utils.Utils;
import com.replaymod.recording.ServerInfoExt;
import com.replaymod.recording.Setting;
import com.replaymod.recording.gui.GuiRecordingControls;
import com.replaymod.recording.mixin.NetworkManagerAccessor;
import com.replaymod.recording.packet.PacketListener;
import com.replaymod.replaystudio.replay.ReplayFile;
import com.replaymod.replaystudio.replay.ReplayMetaData;
import io.netty.channel.Channel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.resources.I18n;
import net.minecraft.network.NetworkManager;
import org.apache.logging.log4j.Logger;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import static com.replaymod.core.versions.MCVer.getMinecraft;

/**
 * Handles connection events and initiates recording if enabled.
 */
public class ConnectionEventHandler {

    private static final String packetHandlerKey = "packet_handler";
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy_MM_dd_HH_mm_ss_SSS");
    private static final Minecraft mc = getMinecraft();

    private final Logger logger;
    private final ReplayMod core;

    private Channel connection;
    private RecordingEventHandler recordingEventHandler;
    private PacketListener packetListener;
    private GuiRecordingControls guiControls;

    public ConnectionEventHandler(Logger logger, ReplayMod core) {
        this.logger = logger;
        this.core = core;
    }

    public void onConnectedToServerEvent(NetworkManager networkManager) {
        try {
            boolean local = networkManager.isLocalChannel();
            boolean recordingEnabled = core.getSettingsRegistry().get(local ? Setting.RECORD_SINGLEPLAYER : Setting.RECORD_SERVER);

            String worldName;
            String serverName = null;
            Boolean serverOverride = null;
            if (local) {
                worldName = mc.getIntegratedServer().getFolderName();
                serverName = worldName;
            } else if (mc.getCurrentServerData() != null) {
                ServerData serverInfo = mc.getCurrentServerData();
                worldName = serverInfo.serverIP;
                if (!I18n.format("selectServer.defaultName").equals(serverInfo.serverName)) {
                    serverName = serverInfo.serverName;
                }

                serverOverride = ServerInfoExt.from(serverInfo).getAutoRecording();
            } else {
                logger.info("Recording not started as the world is neither local nor remote (probably a replay).");
                return;
            }

            boolean autoStart = Setting.shouldAutoStart(recordingEnabled,
                    core.getSettingsRegistry().get(Setting.AUTO_START_RECORDING), serverOverride);
            reset();
            if (!autoStart && ReplayMod.isMinimalMode()) return;

            Channel channel = ((NetworkManagerAccessor) networkManager).getChannel();
            ServerHandshake handshake = new ServerHandshake();
            channel.pipeline().addBefore(packetHandlerKey, "replay_handshake", handshake);
            connection = channel;
            channel.closeFuture().addListener(future -> core.runLater(() -> {
                if (connection == channel) reset();
            }));

            String displayName = serverName;
            if (autoStart) start(channel, local, worldName, displayName, null);
            guiControls = new GuiRecordingControls(packetListener,
                    () -> start(channel, local, worldName, displayName, handshake), this::stop);
            guiControls.register();
        } catch (Exception e) {
            logger.error("Initializing recording controls", e);
            core.printWarningToChat("replaymod.chat.recordingfailed");
        }
    }

    private PacketListener start(Channel channel, boolean local, String worldName, String serverName,
                                 ServerHandshake handshake) {
        if (connection != channel || !channel.isActive() || packetListener != null) return null;
        ReplayFile replayFile = null;
        try {
            String name = DATE_FORMAT.format(LocalDateTime.now());
            Path outputPath = core.getRecordingFolder().resolve(Utils.replayNameToFileName(name));
            replayFile = core.openReplay(outputPath);
            replayFile.writeModInfo(ModCompat.getInstalledNetworkMods());

            ReplayMetaData metaData = new ReplayMetaData();
            metaData.setSingleplayer(local);
            metaData.setServerName(worldName);
            metaData.setCustomServerName(serverName);
            metaData.setGenerator("ReplayMod v" + core.getVersion());
            metaData.setDate(System.currentTimeMillis());
            metaData.setMcVersion(core.getMinecraftVersion());
            PacketListener listener = new PacketListener(core, outputPath, replayFile, metaData);
            packetListener = listener;
            channel.pipeline().addBefore(packetHandlerKey, "replay_recorder", listener);
            if (handshake != null) {
                // Live packets queue on the client thread while the opening state is serialized.
                listener.writeSnapshot(sink -> WorldSnapshot.write(mc, handshake, sink, logger));
            }
            recordingEventHandler = new RecordingEventHandler(listener);
            recordingEventHandler.register();
            core.printInfoToChat("replaymod.chat.recordingstarted");
            return listener;
        } catch (Exception e) {
            if (packetListener != null) {
                detach().discard();
            } else if (replayFile != null) {
                try { replayFile.close(); } catch (Exception closeError) { e.addSuppressed(closeError); }
            }
            logger.error("Starting recording", e);
            core.printWarningToChat("replaymod.chat.recordingfailed");
            return null;
        }
    }

    private void stop() {
        if (packetListener == null) return;
        detach().finish();
    }

    private PacketListener detach() {
        if (connection.pipeline().context(packetListener) != null) {
            connection.pipeline().remove(packetListener);
        }
        if (recordingEventHandler != null) {
            recordingEventHandler.unregister();
            recordingEventHandler = null;
        }
        PacketListener listener = packetListener;
        packetListener = null;
        return listener;
    }

    private void reset() {
        stop();
        connection = null;
        if (guiControls != null) {
            guiControls.unregister();
            guiControls = null;
        }
    }

    public PacketListener getPacketListener() {
        return packetListener;
    }
}
