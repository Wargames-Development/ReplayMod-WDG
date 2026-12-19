package com.replaymod.replay;

import com.github.steveice10.packetlib.io.NetOutput;
import com.github.steveice10.packetlib.tcp.io.ByteBufNetOutput;
import com.google.common.base.Preconditions;
import com.google.common.io.Files;
import com.replaymod.core.ReplayMod;
import com.replaymod.core.mixin.MinecraftAccessor;
import com.replaymod.core.mixin.TimerAccessor;
import com.replaymod.core.utils.Restrictions;
import com.replaymod.replay.compat.ForgeJoinDimension;
import com.replaymod.replay.compat.ForgeReplayPacketBridge;
import com.replaymod.replaystudio.io.ReplayInputStream;
import com.replaymod.replaystudio.replay.ReplayFile;
import cpw.mods.fml.common.network.handshake.NetworkDispatcher;
import de.johni0702.minecraft.gui.utils.EventRegistrations;
import de.johni0702.minecraft.gui.versions.callbacks.PreTickCallback;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandler.Sharable;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.gui.GuiDownloadTerrain;
import net.minecraft.client.gui.GuiErrorScreen;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.EnumConnectionState;
import net.minecraft.network.Packet;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.server.S02PacketChat;
import net.minecraft.network.play.server.S3FPacketCustomPayload;
import net.minecraft.network.play.server.S40PacketDisconnect;
import net.minecraft.network.play.server.S13PacketDestroyEntities;
import net.minecraft.network.play.server.S0EPacketSpawnObject;
import net.minecraft.network.play.server.S1FPacketSetExperience;
import net.minecraft.network.play.server.S11PacketSpawnExperienceOrb;
import net.minecraft.network.play.server.S01PacketJoinGame;
import net.minecraft.network.play.server.S2BPacketChangeGameState;
import net.minecraft.network.play.server.S2EPacketCloseWindow;
import net.minecraft.network.play.server.S2DPacketOpenWindow;
import net.minecraft.network.play.server.S2FPacketSetSlot;
import net.minecraft.network.play.server.S30PacketWindowItems;
import net.minecraft.network.play.server.S06PacketUpdateHealth;
import net.minecraft.network.login.server.S02PacketLoginSuccess;
import net.minecraft.network.play.server.S0FPacketSpawnMob;
import net.minecraft.network.play.server.S10PacketSpawnPainting;
import net.minecraft.network.play.server.S2APacketParticles;
import net.minecraft.network.play.server.S39PacketPlayerAbilities;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S07PacketRespawn;
import net.minecraft.network.play.server.S0CPacketSpawnPlayer;
import net.minecraft.network.play.server.S36PacketSignEditorOpen;
import net.minecraft.network.play.server.S37PacketStatistics;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MathHelper;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;

import net.minecraft.network.play.server.S2CPacketSpawnGlobalEntity;

import net.minecraft.client.resources.I18n;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.World;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;
import java.util.Iterator;

import net.minecraft.world.WorldSettings.GameType;

import net.minecraft.network.play.server.S21PacketChunkData;

import org.apache.commons.io.Charsets;

import java.io.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;

import static com.replaymod.core.versions.MCVer.*;
import static com.replaymod.replay.ReplayModReplay.LOGGER;
import static com.replaymod.replaystudio.util.Utils.readInt;

/**
 * Sends replay packets to netty channels.
 * Even though {@link Sharable}, this should never be added to multiple pipes at once, it may however be re-added when
 * the replay restart from the beginning.
 */
@Sharable
public class FullReplaySender extends ChannelDuplexHandler implements ReplaySender {
    /**
     * These packets are ignored completely during replay.
     */
    private static final List<Class> BAD_PACKETS = Arrays.<Class>asList(
            S06PacketUpdateHealth.class,
            S2DPacketOpenWindow.class,
            S2EPacketCloseWindow.class,
            S2FPacketSetSlot.class,
            S30PacketWindowItems.class,
            S36PacketSignEditorOpen.class,
            S37PacketStatistics.class,
            S1FPacketSetExperience.class,
            S39PacketPlayerAbilities.class
    );

    /**
     * Forge gameplay channels restored during this replay.  Logging only the
     * first packet per channel makes compatibility visible in logs without
     * producing one line for every mod packet.
     */
    private final Set<String> restoredForgeChannels = new HashSet<>();

    /**
     * The replay handler responsible for the current replay.
     */
    private final ReplayHandler replayHandler;

    /**
     * Whether to work in async mode.
     *
     * When in async mode, a separate thread send packets and waits according to their delays.
     * This is default in normal playback mode.
     *
     * When in sync mode, no packets will be sent until {@link #sendPacketsTill(int)} is called.
     * This is used during path playback and video rendering.
     */
    protected boolean asyncMode;

    /**
     * Timestamp of the last packet sent in milliseconds since the start.
     */
    protected int lastTimeStamp;

    /**
     * @see #currentTimeStamp()
     */
    protected int currentTimeStamp;

    /**
     * The replay file.
     */
    protected ReplayFile replayFile;

    /**
     * The channel handler context used to send packets to minecraft.
     */
    protected ChannelHandlerContext ctx;

    /**
     * The replay input stream from which new packets are read.
     * When accessing this stream make sure to synchronize on {@code this} as it's used from multiple threads.
     */
    protected ReplayInputStream replayIn;

    /**
     * The next packet that should be sent.
     * This is required as some actions such as jumping to a specified timestamp have to peek at the next packet.
     */
    protected PacketData nextPacket;

    /**
     * Whether we're currently reading packets from the login phase.
     */
    private boolean loginPhase = true;
    private Integer loginDimension;
    private int currentDimension;

    /**
     * Whether we need to restart the current replay. E.g. when jumping backwards in time
     */
    protected boolean startFromBeginning = true;

    /**
     * Whether to terminate the replay. This only has an effect on the async mode and is {@code true} during sync mode.
     */
    protected volatile boolean terminate;
    private boolean replayTerminated;

    /**
     * The speed of the replay. 1 is normal, 2 is twice as fast, 0.5 is half speed and 0 is frozen
     */
    protected double replaySpeed = 1f;

    /**
     * Whether the world has been loaded and the dirt-screen should go away.
     */
    protected boolean hasWorldLoaded;

    /**
     * The minecraft instance.
     */
    protected Minecraft mc = getMinecraft();

    /**
     * The total length of this replay in milliseconds.
     */
    protected final int replayLength;

    /**
     * Our actual entity id that the server gave to us.
     */
    protected int actualID = -1;

    /**
     * Permit exactly one initial camera pose when Minecraft creates the observer.
     */
    protected boolean allowMovement;

    /**
     * Directory to which resource packs are extracted.
     */
    private final File tempResourcePackFolder = Files.createTempDir();

    private final EventHandler events = new EventHandler();

    /**
     * Create a new replay sender.
     * @param file The replay file
     * @param asyncMode {@code true} for async mode, {@code false} otherwise
     * @see #asyncMode
     */
    public FullReplaySender(ReplayHandler replayHandler, ReplayFile file, boolean asyncMode) throws IOException {
        this.replayHandler = replayHandler;
        this.replayFile = file;
        this.asyncMode = asyncMode;
        this.replayLength = file.getMetaData().getDuration();

        events.register();

        if (asyncMode) {
            new Thread(asyncSender, "replaymod-async-sender").start();
        }
    }

    /**
     * Set whether this replay sender operates in async mode.
     * When in async mode, it will send packets timed from a separate thread.
     * When not in async mode, it will send packets when {@link #sendPacketsTill(int)} is called.
     * @param asyncMode {@code true} to enable async mode
     */
    @Override
    public void setAsyncMode(boolean asyncMode) {
        if (this.asyncMode == asyncMode) return;
        this.asyncMode = asyncMode;
        if (asyncMode) {
            this.terminate = false;
            new Thread(asyncSender, "replaymod-async-sender").start();
        } else {
            this.terminate = true;
        }
    }

    @Override
    public boolean isAsyncMode() {
        return asyncMode;
    }

    /**
     * Set whether this replay sender  to operate in sync mode.
     * When in sync mode, it will send packets when {@link #sendPacketsTill(int)} is called.
     * This call will block until the async worker thread has stopped.
     */
    @Override
    public void setSyncModeAndWait() {
        if (!this.asyncMode) return;
        this.asyncMode = false;
        this.terminate = true;
        synchronized (this) {
            // This will wait for the worker thread to leave the synchronized code part
        }
    }

    /**
     * Return a fake system tile in milliseconds value that respects slowdown/speedup/pause and works in both,
     * sync and async mode.
     * Note: For sync mode this returns the last value passed to {@link #sendPacketsTill(int)}.
     * @return The timestamp in milliseconds since the start of the replay
     */
    @Override
    public int currentTimeStamp() {
        if (asyncMode && !paused()) {
            return (int) ((System.currentTimeMillis() - realTimeStart) * realTimeStartSpeed);
        } else {
            return lastTimeStamp;
        }
    }

    /**
     * Terminate this replay sender.
     */
    public void terminateReplay() {
        if (replayTerminated) {
            return;
        }
        replayTerminated = true;
        terminate = true;
        events.unregister();
        try {
            channelInactive(ctx);
            ctx.channel().pipeline().close();
            FileUtils.deleteDirectory(tempResourcePackFolder);
        } catch(Exception e) {
            e.printStackTrace();
        }
    }

    private class EventHandler extends EventRegistrations {
        { on(PreTickCallback.EVENT, this::onWorldTick); }
        private void onWorldTick() {
            // Spawning a player into an empty chunk (which we might do with the recording player)
            // prevents it from being moved by teleport packets (it essentially gets stuck) because
            // Entity#addedToChunk is not set and it is therefore not updated every tick.
            // To counteract this, we need to manually update it's position if it hasn't been added
            // to any chunk yet.
            if (mc.theWorld != null) {
                for (EntityPlayer playerEntity : ((List<? extends net.minecraft.entity.player.EntityPlayer>) mc.theWorld.playerEntities)) {
                    if (!playerEntity.addedToChunk && playerEntity instanceof EntityOtherPlayerMP) {
                        playerEntity.onLivingUpdate();
                    }
                }
            }
        }
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg)
            throws Exception {
        // When in async mode and the replay sender shut down, then don't send packets
        if(terminate && asyncMode) {
            return;
        }

        // When a packet is sent directly, perform no filtering
        if(msg instanceof Packet) {
            super.channelRead(ctx, msg);
        }

        if (msg instanceof byte[]) {
            try {
                Packet p = deserializePacket((byte[]) msg);

                if (p != null) {
                    p = processPacket(p);
                    if (p != null) {
                        super.channelRead(ctx, p);
                    }

                    // If we do not give minecraft time to tick, there will be dead entity artifacts left in the world
                    // Therefore we have to remove all loaded, dead entities manually if we are in sync mode.
                    // We do this after every SpawnX packet and after the destroy entities packet.
                    if (!asyncMode && mc.theWorld != null) {
                        if (p instanceof S0CPacketSpawnPlayer
                                || p instanceof S0EPacketSpawnObject
                                || p instanceof S0FPacketSpawnMob
                                || p instanceof S2CPacketSpawnGlobalEntity
                                || p instanceof S10PacketSpawnPainting
                                || p instanceof S11PacketSpawnExperienceOrb
                                || p instanceof S13PacketDestroyEntities) {
                            WorldClient world = mc.theWorld;
                            Iterator<Entity> iter = ((java.util.List<net.minecraft.entity.Entity>) world.loadedEntityList).iterator();
                            while (iter.hasNext()) {
                                Entity entity = iter.next();
                                if (entity.isDead) {
                                    int chunkX = entity.chunkCoordX;
                                    int chunkY = entity.chunkCoordZ;
                                    if (entity.addedToChunk && world.getChunkProvider().chunkExists(chunkX, chunkY)) {

                                        world.getChunkFromChunkCoords(chunkX, chunkY).removeEntity(entity);
                                    }

                                    iter.remove();
                                    world.onEntityRemoved(entity);
                                }

                            }
                        }
                    }
                }
            } catch (Exception e) {
                // We'd rather not have a failure parsing one packet screw up the whole replay process
                e.printStackTrace();
            }
        }

    }

    private Packet deserializePacket(byte[] bytes) throws IOException, IllegalAccessException, InstantiationException {
        ByteBuf bb = Unpooled.wrappedBuffer(bytes);
        PacketBuffer pb = new PacketBuffer(bb);

        int i = pb.readVarIntFromBuffer();

        EnumConnectionState state = loginPhase ? EnumConnectionState.LOGIN : EnumConnectionState.PLAY;
        Packet p = Packet.generatePacket(state.func_150755_b(), i);
        p.readPacketData(pb);

        return p;
    }

    /**
     * Process a packet and return the result.
     * @param p The packet to process
     * @return The processed packet or {@code null} if no packet shall be sent
     */
    protected Packet processPacket(Packet p) throws Exception {
        if (p instanceof S02PacketLoginSuccess) {
            loginPhase = false;
            loginDimension = null;
            return p;
        }

        if (p instanceof S3FPacketCustomPayload) {
            S3FPacketCustomPayload packet = (S3FPacketCustomPayload) p;
            if (Restrictions.PLUGIN_CHANNEL.equals(packet.func_149169_c())) {
                final String unknown = replayHandler.getRestrictions().handle(packet);
                if (unknown == null) {
                    return null;
                } else {
                    // Failed to parse options, make sure that under no circumstances further packets are parsed
                    terminateReplay();
                    // Then end replay and show error GUI
                    ReplayMod.instance.runLater(() -> {
                        try {
                            replayHandler.endReplay();
                        } catch (IOException e) {
                            e.printStackTrace();
                        }
                        mc.displayGuiScreen(new GuiErrorScreen(
                                I18n.format("replaymod.error.unknownrestriction1"),
                                I18n.format("replaymod.error.unknownrestriction2", unknown)
                        ));
                    });
                }
            }
        }
        if (p instanceof S40PacketDisconnect) {
            IChatComponent reason = ((S40PacketDisconnect) p).func_149165_c();
            String message = reason.getUnformattedText();
            if ("Please update to view this replay.".equals(message)) {
                // This version of the mod supports replay restrictions so we are allowed
                // to remove this packet.
                return null;
            }
        }

        if(BAD_PACKETS.contains(p.getClass())) return null;

        if (p instanceof S3FPacketCustomPayload) {
            S3FPacketCustomPayload packet = (S3FPacketCustomPayload) p;
            String channelName = packet.func_149169_c();
            Integer override = ForgeJoinDimension.read(packet);
            if (override != null) loginDimension = override;
            // On 1.14+ there's a dedicated OpenWrittenBookS2CPacket now
            if ("MC|BOpen".equals(channelName)) {
                return null;
            }
            String url;
            if ("MC|RPack".equals(channelName) &&
                    (url = new String(packet.func_149168_d(), Charsets.UTF_8)).startsWith("replay://")) {
                int id = Integer.parseInt(url.substring("replay://".length()));
                Map<Integer, String> index = replayFile.getResourcePackIndex();
                if (index != null) {
                    String hash = index.get(id);
                    if (hash != null) {
                        File file = new File(tempResourcePackFolder, hash + ".zip");
                        if (!file.exists()) {
                            IOUtils.copy(replayFile.getResourcePack(hash).get(), new FileOutputStream(file));
                        }
                        setServerResourcePack(file);
                    }
                }
                return null;
            }

            Packet restoredPacket = ForgeReplayPacketBridge.restoreClientboundForgePacket(packet);
            if (restoredPacket != packet) {
                if (restoredForgeChannels.add(channelName)) {
                    LOGGER.info("Replay Forge compatibility: restored custom payload channel '{}' to FMLProxyPacket",
                            channelName);
                }
                p = restoredPacket;
            }
        }

        if(p instanceof S01PacketJoinGame) {
            S01PacketJoinGame packet = (S01PacketJoinGame) p;
            int entId = packet.func_149197_c();
            allowMovement = true;
            actualID = entId;
            entId = -1789435; // Camera entity id should be negative which is an invalid id and can't be used by servers
            // Forge uses ServerHello for the world, but vanilla assigns the camera's
            // dimension directly from JoinGame. Give both the same full-width ID.
            currentDimension = ForgeJoinDimension.resolve(loginDimension, packet.func_149194_f(),
                    packet.func_149198_e().getID(), packet.func_149193_h());
            if (loginDimension != null && loginDimension != 0 && loginDimension != currentDimension) {
                // Forge already consumed ServerHello. Repair the replay channel before
                // handleJoinGame creates the WorldClient and selects its sky renderer.
                NetworkDispatcher dispatcher = ctx.channel().attr(NetworkDispatcher.FML_DISPATCHER).get();
                if (dispatcher != null) dispatcher.setOverrideDimension(currentDimension);
                LOGGER.info("Corrected stale replay login dimension {} to snapshot dimension {}",
                        loginDimension, currentDimension);
            }
            loginDimension = null;
            hasWorldLoaded = false;
            EnumDifficulty difficulty = packet.func_149192_g();
            int maxPlayers = packet.func_149193_h();
            WorldType worldType = packet.func_149196_i();

            p = new S01PacketJoinGame(entId, GameType.ADVENTURE, false, currentDimension,
                    difficulty, maxPlayers, worldType);
        }

        if(p instanceof S07PacketRespawn) {
            S07PacketRespawn respawn = (S07PacketRespawn) p;
            if (respawn.func_149082_c() != currentDimension) {
                currentDimension = respawn.func_149082_c();
                // A seek between Respawn and PlayerPosLook must finish loading the destination.
                hasWorldLoaded = false;
            }
            p = new S07PacketRespawn(respawn.func_149082_c(),
                    respawn.func_149081_d(), respawn.func_149080_f(),
                    GameType.ADVENTURE);
            allowMovement = true;
        }

        if (p instanceof S08PacketPlayerPosLook) {
            // Later corrections belong to the recorder (including seat changes and
            // dismounts), regardless of how far the viewer has flown from them.
            if (!allowMovement) return null;
            allowMovement = false;
            hasWorldLoaded = true;
            if (replayHandler.shouldSuppressCameraMovements()) {
                ReplayMod.instance.runLater(() -> {
                    if (mc.currentScreen instanceof GuiDownloadTerrain) mc.displayGuiScreen(null);
                });
                return null;
            }
            // Vanilla applies the opening pose in packet order and closes the
            // terrain screen. A separate queued teleport can outlive that world.
        }

        if(p instanceof S2BPacketChangeGameState) {
            S2BPacketChangeGameState pg = (S2BPacketChangeGameState)p;
            // only allow the following packets:
            // 1 - End raining
            // 2 - Begin raining
            //
            // The following values are to control sky color (e.g. if thunderstorm)
            // 7 - Fade value
            // 8 - Fade time
            if (!Arrays.asList(
                    1,
                    2,
                    7,
                    8
            ).contains(pg.func_149138_c())) {
                return null;
            }
        }

        if (p instanceof S02PacketChat) {
            if (!ReplayModReplay.instance.getCore().getSettingsRegistry().get(Setting.SHOW_CHAT)) {
                return null;
            }
        }

        return asyncMode ? processPacketAsync(p) : processPacketSync(p);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void channelActive(ChannelHandlerContext ctx) throws Exception {
        this.ctx = ctx;
        super.channelActive(ctx);
    }

    @Override
    public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
        // The embedded channel's event loop will consider every thread to be in it and as such provides no
        // guarantees that only one thread is using the pipeline at any one time.
        // For reading the replay sender (either sync or async) is the only thread ever writing.
        // For writing it may very well happen that multiple threads want to use the pipline at the same time.
        // It's unclear whether the EmbeddedChannel is supposed to be thread-safe (the behavior of the event loop
        // does suggest that). However it seems like it either isn't (likely) or there is a race condition.
        // See: https://www.replaymod.com/forum/thread/1752#post8045 (https://paste.replaymod.com/lotacatuwo)
        // To work around this issue, we just outright drop all write/flush requests (they aren't needed anyway).
        // This still leaves channel handlers upstream with the threading issue but they all seem to cope well with it.
        promise.setSuccess();
    }

    @Override
    public void flush(ChannelHandlerContext ctx) throws Exception {
        // See write method above
    }

    /**
     * Returns the speed of the replay. 1 being normal speed, 0.5 half and 2 twice as fast.
     * If 0 is returned, the replay is paused.
     * @return speed multiplier
     */
    @Override
    public double getReplaySpeed() {
        if(!paused()) return replaySpeed;
        else return 0;
    }

    /**
     * Set the speed of the replay. 1 being normal speed, 0.5 half and 2 twice as fast.
     * The speed may not be set to 0 nor to negative values.
     * @param d Speed multiplier
     */
    @Override
    public void setReplaySpeed(final double d) {
        if (d != 0) {
            this.replaySpeed = d;
            this.realTimeStartSpeed = d;
            this.realTimeStart = System.currentTimeMillis() - (long) (lastTimeStamp / d);
        }
        TimerAccessor timer = (TimerAccessor) ((MinecraftAccessor) mc).getTimer();
        timer.setTimerSpeed((float) d);
    }

    /////////////////////////////////////////////////////////
    //       Asynchronous packet processing                //
    /////////////////////////////////////////////////////////

    /**
     * Timestamp in milliseconds of when we started (or would have started when taking pauses and speed into account)
     * the playback of the replay.
     * Updated only when replay speed changes or on pause/unpause but definitely not on every packet to prevent gradual
     * drifting.
     */
    private long realTimeStart;

    /**
     * The replay speed used for {@link #realTimeStart}.
     * If the target speed differs from this one, the timestamp is recalculated.
     */
    private double realTimeStartSpeed;

    /**
     * There is no waiting performed until a packet with at least this timestamp is reached (but not yet sent).
     * If this is -1, then timing is normal.
     */
    private long desiredTimeStamp = -1;

    /**
     * Runnable which performs timed dispatching of packets from the input stream.
     */
    private Runnable asyncSender = new Runnable() {
        public void run() {
            try {
                while (ctx == null && !terminate) {
                    Thread.sleep(10);
                }
                REPLAY_LOOP:
                while (!terminate) {
                    synchronized (FullReplaySender.this) {
                        if (replayIn == null) {
                            replayIn = replayFile.getPacketData(getPacketTypeRegistry(true));
                        }
                        // Packet loop
                        while (true) {
                            try {
                                // When playback is paused and the world has loaded (we don't want any dirt-screens) we sleep
                                while (paused() && hasWorldLoaded) {
                                    // Unless we are going to terminate, restart or jump
                                    if (terminate || startFromBeginning || desiredTimeStamp != -1) {
                                        break;
                                    }
                                    Thread.sleep(10);
                                }

                                if (terminate) {
                                    break REPLAY_LOOP;
                                }

                                if (startFromBeginning) {
                                    // In case we need to restart from the beginning
                                    // break out of the loop sending all packets which will
                                    // cause the replay to be restarted by the outer loop
                                    break;
                                }

                                // Read the next packet if we don't already have one
                                if (nextPacket == null) {
                                    nextPacket = new PacketData(replayIn, loginPhase);
                                }

                                int nextTimeStamp = nextPacket.timestamp;

                                // If we aren't jumping and the world has already been loaded (no dirt-screens) then wait
                                // the required amount to get proper packet timing
                                if (!isHurrying() && hasWorldLoaded) {
                                    // Timestamp of when the next packet should be sent
                                    long expectedTime = realTimeStart + (long) (nextTimeStamp / replaySpeed);
                                    long now = System.currentTimeMillis();
                                    // If the packet should not yet be sent, wait a bit
                                    if (expectedTime > now) {
                                        // Keep pause/sync takeover responsive even across
                                        // long gaps with no recorded packets. Re-evaluate
                                        // speed and seek flags before dispatching anything.
                                        Thread.sleep(Math.min(10, expectedTime - now));
                                        continue;
                                    }
                                }

                                // Process packet
                                channelRead(ctx, nextPacket.bytes);
                                if (!hasWorldLoaded && !ctx.channel().isOpen()) {
                                    throw new IllegalStateException("Forge closed the replay connection during login.");
                                }
                                nextPacket = null;

                                lastTimeStamp = nextTimeStamp;

                                // In case we finished jumping
                                // We need to check that we aren't planing to restart so we don't accidentally run this
                                // code before we actually restarted
                                if (isHurrying() && hasWorldLoaded && lastTimeStamp > desiredTimeStamp && !startFromBeginning) {
                                    desiredTimeStamp = -1;

                                    replayHandler.moveCameraToTargetPosition();

                                    // Pause after jumping (this will also reset realTimeStart accordingly)
                                    setReplaySpeed(0);
                                }
                            } catch (EOFException eof) {
                                if (!hasWorldLoaded) {
                                    throw new IOException("Recording ended before the world loaded.", eof);
                                }
                                // Reached end of file
                                // Pause the replay which will cause it to freeze before getting restarted
                                setReplaySpeed(0);
                                // Then wait until the user tells us to continue
                                while (paused() && hasWorldLoaded && desiredTimeStamp == -1 && !terminate) {
                                    Thread.sleep(10);
                                }

                                if (terminate) {
                                    break REPLAY_LOOP;
                                }
                                break;
                            } catch (IOException e) {
                                throw e;
                            }
                        }

                        // Restart the replay.
                        hasWorldLoaded = false;
                        lastTimeStamp = 0;
                        loginPhase = true;
                        startFromBeginning = false;
                        nextPacket = null;
                        realTimeStart = System.currentTimeMillis();
                        if (replayIn != null) {
                            replayIn.close();
                            replayIn = null;
                        }
                        ReplayMod.instance.runSync(replayHandler::restartedReplay);
                    }
                }
            } catch (Exception e) {
                if (terminate) return;
                LOGGER.error("Replay playback failed", e);
                ReplayMod.instance.runLater(() -> {
                    if (terminate || ReplayModReplay.instance.getReplayHandler() != replayHandler) return;
                    try {
                        replayHandler.endReplay();
                    } catch (IOException closeError) {
                        LOGGER.error("Could not close failed replay", closeError);
                    }
                    mc.displayGuiScreen(new GuiErrorScreen("Recording playback failed",
                            "Check the recording and mod versions. See the client log for details."));
                });
            }
        }
    };

    /**
     * Return whether this replay sender is currently rushing. When rushing, all packets are sent without waiting until
     * a specified timestamp is passed.
     * @return {@code true} if currently rushing, {@code false} otherwise
     */
    public boolean isHurrying() {
        return desiredTimeStamp != -1;
    }

    /**
     * Cancels the hurrying.
     */
    public void stopHurrying() {
        desiredTimeStamp = -1;
    }

    /**
     * Return the timestamp to which this replay sender is currently rushing. All packets with an lower or equal
     * timestamp will be sent out without any sleeping.
     * @return The timestamp in milliseconds since the start of the replay
     */
    public long getDesiredTimestamp() {
        return desiredTimeStamp;
    }

    /**
     * Jumps to the specified timestamp when in async mode by rushing all packets until one with a timestamp greater
     * than the specified timestamp is found.
     * If the timestamp has already passed, this causes the replay to restart and then rush all packets.
     * @param millis Timestamp in milliseconds since the start of the replay
     */
    @Override
    public void jumpToTime(int millis) {
        Preconditions.checkState(asyncMode, "Can only jump in async mode. Use sendPacketsTill(int) instead.");
        if(millis < lastTimeStamp && !isHurrying()) {
            startFromBeginning = true;
        }

        desiredTimeStamp = millis;
    }

    protected Packet processPacketAsync(Packet p) {
        //If hurrying, ignore some packets, except for short durations
        if(desiredTimeStamp - lastTimeStamp > 1000) {
            if(p instanceof S2APacketParticles) return null;

            if(p instanceof S0EPacketSpawnObject) {
                S0EPacketSpawnObject pso = (S0EPacketSpawnObject)p;
                int type = pso.func_148993_l();
                if(type == 76) { // Firework rocket
                    return null;
                }
            }
        }
        return p;
    }

    /////////////////////////////////////////////////////////
    //        Synchronous packet processing                //
    /////////////////////////////////////////////////////////

    /** A bounded main-thread seek slice. Export/playback keep their exact blocking API below. */
    public boolean sendPacketsTillSlice(int timestamp, long budgetNanos, Runnable processPackets) {
        Preconditions.checkState(!asyncMode, "Editor seek must own the synchronous sender.");
        if (ctx == null) return false;
        long started = System.nanoTime();
        try {
            synchronized (this) {
                if (timestamp < lastTimeStamp) {
                    rewindEditorSeek();
                    // World teardown itself may consume the frame budget.
                    if (System.nanoTime() - started >= budgetNanos) return false;
                }
                // Cheap mod packets can arrive in bursts of thousands. Yield on elapsed
                // time, not packet count, and always allow at least one packet to run.
                do {
                    if (nextPacket == null) {
                        try { nextPacket = readEditorSeekPacket(); }
                        catch (EOFException end) {
                            if (!hasWorldLoaded) throw new IOException("The recording ended before the replay world finished loading.");
                            lastTimeStamp = timestamp; return true;
                        }
                    }
                    if (nextPacket.timestamp > timestamp && hasWorldLoaded) { lastTimeStamp = timestamp; return true; }
                    PacketData packet = nextPacket; nextPacket = null;
                    channelRead(ctx, packet.bytes);
                    // Keep queued vanilla changes ordered with inline Forge handlers.
                    processPackets.run();
                    // Login and dimension transfers can need packets beyond the requested
                    // time. Keep the logical cursor at the target while loading so the next
                    // slice continues, but an earlier request can still rewind out of it.
                    lastTimeStamp = Math.min(timestamp, packet.timestamp);
                } while (System.nanoTime() - started < budgetNanos);
                return false;
            }
        } catch (Exception error) { throw new IllegalStateException("Could not update the replay preview.", error); }
    }
    protected PacketData readEditorSeekPacket() throws IOException {
        if (replayIn == null) replayIn = replayFile.getPacketData(getPacketTypeRegistry(true));
        return new PacketData(replayIn, loginPhase);
    }
    protected void rewindEditorSeek() throws IOException {
        hasWorldLoaded = false; lastTimeStamp = 0;
        if (replayIn != null) { replayIn.close(); replayIn = null; }
        loginPhase = true; startFromBeginning = false; nextPacket = null;
        replayHandler.restartedReplay();
    }

    /**
     * Sends all packets until the specified timestamp is reached (inclusive).
     * If the timestamp is smaller than the last packet sent, the replay is restarted from the beginning.
     * @param timestamp The timestamp in milliseconds since the beginning of this replay
     */
    @Override
    public void sendPacketsTill(int timestamp) {
        Preconditions.checkState(!asyncMode, "This method cannot be used in async mode. Use jumpToTime(int) instead.");
        try {
            while (ctx == null && !terminate) { // Make sure channel is ready
                Thread.sleep(10);
            }

            synchronized (this) {
                if (timestamp == lastTimeStamp) { // Do nothing if we're already there
                    return;
                }
                if (timestamp < lastTimeStamp) { // Restart the replay if we need to go backwards in time
                    hasWorldLoaded = false;
                    lastTimeStamp = 0;
                    if (replayIn != null) {
                        replayIn.close();
                        replayIn = null;
                    }
                    loginPhase = true;
                    startFromBeginning = false;
                    nextPacket = null;
                    replayHandler.restartedReplay();
                }

                while (true) { // Send packets
                    try {
                        PacketData pd;
                        if (nextPacket != null) {
                            // If there is still a packet left from before, use it first
                            pd = nextPacket;
                            nextPacket = null;
                        } else {
                            // Otherwise read one from the input stream
                            pd = readEditorSeekPacket();
                        }

                        int nextTimeStamp = pd.timestamp;
                        if (nextTimeStamp > timestamp) {
                            // We are done sending all packets
                            nextPacket = pd;
                            break;
                        }

                        // Process packet
                        channelRead(ctx, pd.bytes);
                        // Login/JoinGame must be applied before the next REGISTER
                        // packet enters Forge's handshake handlers. Also bounds the
                        // receive queue during synchronous preview and export.
                        processSyncPackets();
                    } catch (EOFException eof) {
                        // Shit! We hit the end before finishing our job! What shall we do now?
                        // well, let's just pretend we're done...
                        replayIn = null;
                        break;
                    } catch (IOException e) {
                        e.printStackTrace();
                    }
                }

                // This might be required if we change to async mode anytime soon
                realTimeStart = System.currentTimeMillis() - (long) (timestamp / replaySpeed);
                lastTimeStamp = timestamp;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    protected void processSyncPackets() {
        replayHandler.processReplayPackets();
    }

    protected static void settleChunkUnloadPose(Entity entity) {
        if (entity instanceof com.replaymod.replay.compat.ReplayVehiclePose) {
            // MCHR can settle its network target directly. Four simulation ticks
            // also advance flight, wheels, rotors and effects during chunk handoff.
            ((com.replaymod.replay.compat.ReplayVehiclePose)entity).replayMod$settlePose();
        } else {
            // Vanilla's longest network interpolation needs four updates.
            for (int i = 0; i < 4; i++) entity.onUpdate();
        }
    }

    protected Packet processPacketSync(Packet p) {
        if (p instanceof S21PacketChunkData && ((S21PacketChunkData) p).func_149276_g() == 0) {
            S21PacketChunkData packet = (S21PacketChunkData) p;
            int x = packet.func_149273_e();
            int z = packet.func_149271_f();
            World world = mc.theWorld;
            if (world == null) {
                // During a synchronous replay restart, unload packets can be encountered
                // before the JoinGame packet has recreated the client world. There is
                // nothing to unload at that point, so drop only this stale unload packet
                // instead of dereferencing a null world and flooding the seek with errors.
                return null;
            }
            IChunkProvider chunkProvider = world.getChunkProvider();
            Chunk chunk = chunkProvider.provideChunk(x, z);
            if (!chunk.isEmpty()) {
                List<Entity> entitiesInChunk = new ArrayList<>();
                // Gather all entities in that chunk
                for (Collection<Entity> entityList : chunk.entityLists) {
                    entitiesInChunk.addAll(entityList);
                }
                for (Entity entity : entitiesInChunk) {
                    settleChunkUnloadPose(entity);

                    // Check whether the entity has left the chunk
                    int chunkX = MathHelper.floor_double(entity.posX / 16);
                    int chunkZ = MathHelper.floor_double(entity.posZ / 16);
                    if (entity.chunkCoordX != chunkX || entity.chunkCoordZ != chunkZ) {
                        // Entity has left the chunk
                        chunk.removeEntityAtIndex(entity, entity.chunkCoordY);
                        Chunk newChunk = chunkProvider.chunkExists(chunkX, chunkZ)
                                ? chunkProvider.provideChunk(chunkX, chunkZ) : null;
                        if (newChunk != null) {
                            newChunk.addEntity(entity);
                        } else {
                            // Entity has left all loaded chunks
                            entity.addedToChunk = false;
                        }
                    } else {
                        // When entities remain in a chunk that's to be unloaded, they'll only be added to a unload
                        // queue and remain loaded as before until the next tick (which during jumping is way off).
                        // So, if they are re-spawned with the same entity id, MC actually cleans up the old entity and
                        // then adds the new one but leaves the unload queue as is.
                        // Finally, on the next tick the legitimate entity will be unloaded because it's part of the
                        // unload queue (entities .equals based purely on their id). However, the old entity object
                        // is used to determine the chunk the entity is removed from and in this case that'll allow the
                        // legitimate entity to remain registered in a loaded chunk, causing them to still be rendered.
                        //
                        // The usual removal-due-to-chunk-unload process will, without touching the entityList, call
                        // onEntityRemoved. In that method WorldClient checks to see whether the entity is still in the
                        // entityList (which it is) and then adds it to the entitySpawnQueue.
                        // As the final result the entity will remain loaded.
                        // To get the same result without ticking, we just remove the entity from the to-be-unloaded
                        // chunk but keep it loaded otherwise. They won't be rendered because they're not part of any
                        // chunk and will be removed properly if the server decides to re-spawn the entity.
                        chunk.removeEntityAtIndex(entity, entity.chunkCoordY);
                        entity.addedToChunk = false;
                    }
                }
            }
        }
        return p; // During synchronous playback everything is sent normally
    }

    protected static final class PacketData {
        private static final com.github.steveice10.netty.buffer.ByteBuf byteBuf = com.github.steveice10.netty.buffer.Unpooled.buffer();
        private static final NetOutput netOutput = new ByteBufNetOutput(byteBuf);

        private final int timestamp;
        private final byte[] bytes;

        PacketData(int timestamp, byte[] bytes) { this.timestamp = timestamp; this.bytes = bytes; }

        PacketData(ReplayInputStream in, boolean loginPhase) throws IOException {
            if (ReplayMod.isMinimalMode()) {
                // Minimal mode, we can only read our exact protocol version and cannot use ReplayStudio
                timestamp = readInt(in);
                int length = readInt(in);
                if (timestamp == -1 || length == -1) {
                    throw new EOFException();
                }
                bytes = new byte[length];
                IOUtils.readFully(in, bytes);
            } else {
                com.replaymod.replaystudio.PacketData data = in.readPacket();
                if (data == null) {
                    throw new EOFException();
                }
                timestamp = (int) data.getTime();
                com.replaymod.replaystudio.protocol.Packet packet = data.getPacket();
                // We need to re-encode ReplayStudio packets, so we can later decode them as NMS packets
                // The main reason we aren't reading them as NMS packets is that we want ReplayStudio to be able
                // to apply ViaVersion (and potentially other magic) to it.
                synchronized (byteBuf) {
                    byteBuf.markReaderIndex(); // Mark the current reader and writer index (should be at start)
                    byteBuf.markWriterIndex();

                    netOutput.writeVarInt(packet.getId());
                    int idSize = byteBuf.readableBytes();
                    int contentSize = packet.getBuf().readableBytes();
                    bytes = new byte[idSize + contentSize]; // Create bytes array of sufficient size
                    byteBuf.readBytes(bytes, 0, idSize);
                    packet.getBuf().readBytes(bytes, idSize, contentSize);

                    byteBuf.resetReaderIndex(); // Reset reader & writer index for next use
                    byteBuf.resetWriterIndex();
                }
                packet.getBuf().release();
            }
        }
    }
}
