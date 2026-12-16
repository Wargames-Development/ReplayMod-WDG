package com.replaymod.editor.gui;

import com.replaymod.core.ReplayMod;
import com.replaymod.core.versions.MCVer;
import com.replaymod.core.utils.LegacyChunkPacket;
import com.replaymod.editor.ReplayModEditor;
import com.replaymod.replaystudio.PacketData;
import com.replaymod.replaystudio.data.Marker;
import com.replaymod.replaystudio.filter.StreamFilter;
import com.replaymod.replaystudio.io.ReplayInputStream;
import com.replaymod.replaystudio.io.ReplayOutputStream;
import com.replaymod.replaystudio.protocol.Packet;
import com.replaymod.replaystudio.protocol.PacketType;
import com.replaymod.replaystudio.protocol.PacketTypeRegistry;
import com.replaymod.replaystudio.us.myles.ViaVersion.api.protocol.ProtocolVersion;
import com.replaymod.replaystudio.replay.ReplayFile;
import com.replaymod.replaystudio.replay.ReplayMetaData;
import com.replaymod.replaystudio.stream.IteratorStream;
import com.replaymod.replaystudio.us.myles.ViaVersion.api.Pair;
import com.replaymod.replaystudio.util.Utils;
import org.apache.commons.io.FilenameUtils;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public class MarkerProcessor {
    /**
     * Signals the start of a section which is to be cut from the replay.
     */
    public static final String MARKER_NAME_START_CUT = "_RM_START_CUT";
    /**
     * Signals the end of a section which is to be cut from the replay.
     */
    public static final String MARKER_NAME_END_CUT = "_RM_END_CUT";
    /**
     * Signals the point at which a replay is to be split into multiple replays.
     * If it is found in a section which is to be cut, that section will be cut from both replays.
     */
    public static final String MARKER_NAME_SPLIT = "_RM_SPLIT";

    private static boolean hasWork(Path path) throws IOException {
        try (ReplayFile inputReplayFile = ReplayMod.instance.openReplay(path)) {
            return inputReplayFile.getMarkers().or(HashSet::new).stream().anyMatch(m -> m.getName() != null && m.getName().startsWith("_RM_"));
        }
    }

    public static boolean producesAnyOutput(ReplayFile replayFile) throws IOException {
        return !getOutputSuffixes(replayFile).isEmpty();
    }

    private enum OutputState {
        /** A new output file has begun but not data has been written yet. */
        NotYetWriting,
        /** Currently writing data to the active output file. */
        Writing,
        /** Currently not writing data. */
        Paused,
    }

    private static List<String> getOutputSuffixes(ReplayFile inputReplayFile) throws IOException {
        List<Marker> markers = inputReplayFile.getMarkers().or(HashSet::new)
                .stream().sorted(Comparator.comparing(Marker::getTime)).collect(Collectors.toList());
        int nextSuffix = 0;
        List<String> suffixes = new ArrayList<>();
        OutputState state = OutputState.Writing;
        for (Marker marker : markers) {
            if (MARKER_NAME_START_CUT.equals(marker.getName())) {
                if (marker.getTime() == 0) {
                    // Special case: Automatic recording has been disabled
                    state = OutputState.NotYetWriting;
                } else {
                    state = OutputState.Paused;
                }
            } else if (MARKER_NAME_END_CUT.equals(marker.getName())) {
                state = OutputState.Writing;
            } else if (MARKER_NAME_SPLIT.equals(marker.getName())) {
                switch (state) {
                    case NotYetWriting:
                        break;
                    case Writing:
                        suffixes.add("_" + nextSuffix++);
                        state = OutputState.Writing;
                        break;
                    case Paused:
                        suffixes.add("_" + nextSuffix++);
                        state = OutputState.NotYetWriting;
                        break;
                }
            }
        }
        if (state != OutputState.NotYetWriting) {
            suffixes.add("_" + nextSuffix);
        }

        if (suffixes.size() == 1) {
            // If there's only one output, it can keep the name of the input
            return Collections.singletonList("");
        }
        return suffixes;
    }

    public static List<Pair<Path, ReplayMetaData>> apply(Path path, Consumer<Float> progress) throws IOException {
        ReplayMod mod = ReplayMod.instance;
        if (!hasWork(path)) {
            ReplayMetaData metaData;
            try (ReplayFile inputReplayFile = mod.openReplay(path)) {
                metaData = inputReplayFile.getMetaData();
            }
            return Collections.singletonList(new Pair<>(path, metaData));
        }

        String replayName = FilenameUtils.getBaseName(path.getFileName().toString());
        int splitCounter = 0;

        PacketTypeRegistry registry = MCVer.getPacketTypeRegistry(true);
        // Check before moving the recording or creating any split outputs. Widening a header
        // back afterwards cannot recover sections discarded by ReplayStudio's 16-section codec.
        boolean nativeTerrain = hasUnsupportedChunkMasks(path, registry);
        if (nativeTerrain && !hasSeparateRecordings(path)) {
            ReplayModEditor.LOGGER.warn("Skipping replay cuts/splits for {}: chunk masks exceed 16 bits. "
                    + "The complete original recording has been preserved.", path);
            mod.runLater(() -> mod.printWarningToChat("replaymod.chat.unsupportedchunkmasks"));
            progress.accept(1f);
            try (ReplayFile inputReplayFile = mod.openReplay(path)) {
                return Collections.singletonList(new Pair<>(path, inputReplayFile.getMetaData()));
            }
        }
        ChunkSquashFilter squashFilter = new ChunkSquashFilter();

        List<Pair<Path, ReplayMetaData>> outputPaths = new ArrayList<>();

        Path rawFolder = ReplayMod.instance.getRawReplayFolder();
        Path inputPath = rawFolder.resolve(path.getFileName());
        for (int i = 1; Files.exists(inputPath); i++) {
            inputPath = inputPath.resolveSibling(replayName + "." + i + ".mcpr");
        }
        Files.createDirectories(inputPath.getParent());
        Files.move(path, inputPath);

        try (ReplayFile inputReplayFile = mod.openReplay(inputPath)) {
            List<Marker> markers = inputReplayFile.getMarkers().or(HashSet::new)
                    .stream().sorted(Comparator.comparing(Marker::getTime)).collect(Collectors.toList());
            Iterator<Marker> markerIterator = markers.iterator();
            Iterator<String> outputFileSuffixes = getOutputSuffixes(inputReplayFile).iterator();
            int packetIndex = 0, terrainStart = 0, worldStart = 0;

            int inputDuration = inputReplayFile.getMetaData().getDuration();
            ReplayInputStream replayInputStream = inputReplayFile.getPacketData(registry);
            int timeOffset = 0;
            ChunkSquashFilter cutFilter = null;
            int startCutOffset = 0;
            PacketData nextPacket = replayInputStream.readPacket();
            Marker nextMarker = markerIterator.next();

            while (nextPacket != null && outputFileSuffixes.hasNext()) {
                Path outputPath = path.resolveSibling(replayName + outputFileSuffixes.next() + ".mcpr");
                try (ReplayFile outputReplayFile = mod.openReplay(null, outputPath)) {
                    long duration = 0;
                    Set<Marker> outputMarkers = new HashSet<>();
                    ReplayMetaData metaData = inputReplayFile.getMetaData();
                    metaData.setDate(metaData.getDate() + timeOffset);

                    try (ReplayOutputStream replayOutputStream = outputReplayFile.writePacketData()) {
                        if (cutFilter != null) {
                            cutFilter.release();
                            cutFilter = squashFilter.copy();
                        } else if (splitCounter > 0) {
                            List<PacketData> packets = new ArrayList<>();
                            squashFilter.copy().onEnd(
                                    new IteratorStream(packets.listIterator(), (StreamFilter) null),
                                    timeOffset
                            );
                            for (PacketData packet : packets) {
                                replayOutputStream.write(0, normalizeSynthesized1710ChunkPacket(packet.getPacket()));
                            }
                            if (nativeTerrain) copyTerrain(inputReplayFile, registry, worldStart, packetIndex, replayOutputStream, 0);
                        }
                        boolean hasFurtherOutputs = outputFileSuffixes.hasNext();

                        while (nextPacket != null) {
                            if (nextMarker != null && nextPacket.getTime() >= nextMarker.getTime()) {
                                if (MARKER_NAME_START_CUT.equals(nextMarker.getName())) {
                                    if (cutFilter != null) {
                                        cutFilter.release();
                                    }
                                    startCutOffset = nextMarker.getTime();
                                    terrainStart = packetIndex;
                                    cutFilter = new ChunkSquashFilter();
                                } else if (MARKER_NAME_END_CUT.equals(nextMarker.getName())) {
                                    timeOffset += nextMarker.getTime() - startCutOffset;
                                    if (cutFilter != null) {
                                        List<PacketData> packets = new ArrayList<>();
                                        cutFilter.onEnd(
                                                new IteratorStream(packets.listIterator(), (StreamFilter) null),
                                                nextMarker.getTime()
                                        );
                                        for (PacketData packet : packets) {
                                            replayOutputStream.write(nextMarker.getTime() - timeOffset, normalizeSynthesized1710ChunkPacket(packet.getPacket()));
                                        }
                                        if (nativeTerrain) copyTerrain(inputReplayFile, registry, Math.max(worldStart, terrainStart),
                                                packetIndex, replayOutputStream, nextMarker.getTime() - timeOffset);
                                        cutFilter = null;
                                    }
                                } else if (MARKER_NAME_SPLIT.equals(nextMarker.getName())) {
                                    splitCounter++;
                                    timeOffset = nextMarker.getTime();
                                    startCutOffset = timeOffset;
                                    terrainStart = 0; // A new file needs the whole world's opening state.
                                    nextMarker = markerIterator.hasNext() ? markerIterator.next() : null;
                                    break;
                                } else {
                                    nextMarker.setTime(nextMarker.getTime() - timeOffset);
                                    outputMarkers.add(nextMarker);
                                }
                                nextMarker = markerIterator.hasNext() ? markerIterator.next() : null;
                                continue;
                            }

                            PacketType type = nextPacket.getPacket().getType();
                            boolean terrain = nativeTerrain && isTerrain(type);
                            if (type == PacketType.JoinGame || type == PacketType.Respawn) worldStart = packetIndex + 1;
                            if (hasFurtherOutputs && !terrain) {
                                squashFilter.onPacket(null, nextPacket);
                            }
                            if (cutFilter != null) {
                                if (!terrain) cutFilter.onPacket(null, nextPacket);
                            } else {
                                replayOutputStream.write(nextPacket.getTime() - timeOffset, nextPacket.getPacket().copy());
                                duration = nextPacket.getTime() - timeOffset;
                            }
                            nextPacket.release();
                            packetIndex++;
                            nextPacket = replayInputStream.readPacket();
                            if (nextPacket != null) {
                                progress.accept((float) nextPacket.getTime() / (float) inputDuration);
                            } else {
                                progress.accept(1f);
                            }
                        }
                    }

                    metaData.setDuration((int) duration);
                    outputReplayFile.writeMetaData(registry, metaData);

                    outputReplayFile.writeMarkers(outputMarkers);

                    outputReplayFile.writeModInfo(inputReplayFile.getModInfo());

                    // We could filter these but ReplayStudio doesn't yet provide a nice method for determining
                    // which ones are used.
                    Map<Integer, String> resourcePackIndex = inputReplayFile.getResourcePackIndex();
                    if (resourcePackIndex != null) {
                        outputReplayFile.writeResourcePackIndex(resourcePackIndex);
                        for (String hash : resourcePackIndex.values()) {
                            try (InputStream in = inputReplayFile.getResourcePack(hash).get();
                                 OutputStream out = outputReplayFile.writeResourcePack(hash)) {
                                Utils.copy(in, out);
                            }
                        }
                    }

                    outputReplayFile.save();

                    outputPaths.add(new Pair(outputPath, metaData));
                }
            }

            squashFilter.release();
            if (cutFilter != null) {
                cutFilter.release();
            }
        }

        return outputPaths;
    }

    // Stop inserts a split inside a cut. A later Start ends that cut.
    private static boolean hasSeparateRecordings(Path path) throws IOException {
        try (ReplayFile replay = ReplayMod.instance.openReplay(path)) {
            if (getOutputSuffixes(replay).size() < 2) return false;
            boolean cutting = false;
            for (Marker marker : replay.getMarkers().or(HashSet::new).stream()
                    .sorted(Comparator.comparing(Marker::getTime)).collect(Collectors.toList())) {
                if (MARKER_NAME_START_CUT.equals(marker.getName())) cutting = true;
                if (MARKER_NAME_END_CUT.equals(marker.getName())) cutting = false;
                if (cutting && MARKER_NAME_SPLIT.equals(marker.getName())) return true;
            }
            return false;
        }
    }

    private static boolean isTerrain(PacketType type) {
        return type == PacketType.ChunkData || type == PacketType.BulkChunkData || type == PacketType.UnloadChunk
                || type == PacketType.BlockChange || type == PacketType.MultiBlockChange
                || type == PacketType.UpdateTileEntity || type == PacketType.UpdateSign;
    }

    // Stream native chunks and their updates in wire order at the resume timestamp.
    // Re-reading the raw archive bounds memory even for long multiplayer sessions.
    private static void copyTerrain(ReplayFile replay, PacketTypeRegistry registry, int start, int end,
                                    ReplayOutputStream output, int time) throws IOException {
        try (ReplayInputStream input = replay.getPacketData(registry)) {
            for (int i = 0; i < end; i++) {
                PacketData data = input.readPacket();
                if (data == null) throw new IOException("Incomplete replay while restoring terrain");
                try {
                    if (i >= start && isTerrain(data.getPacket().getType())) {
                        output.write(time, data.getPacket().copy());
                    }
                } finally {
                    data.release();
                }
            }
        }
    }

    private static boolean hasUnsupportedChunkMasks(Path path, PacketTypeRegistry registry) throws IOException {
        try (ReplayFile replay = ReplayMod.instance.openReplay(path);
             ReplayInputStream input = replay.getPacketData(registry)) {
            PacketData data;
            while ((data = input.readPacket()) != null) {
                try {
                    Packet packet = data.getPacket();
                    if (packet.atLeast(ProtocolVersion.v1_8)) continue;
                    PacketType type = packet.getType();
                    if (type != PacketType.ChunkData && type != PacketType.BulkChunkData) continue;
                    byte[] bytes = new byte[packet.getBuf().readableBytes()];
                    packet.getBuf().getBytes(packet.getBuf().readerIndex(), bytes);
                    if (!(type == PacketType.ChunkData ? LegacyChunkPacket.canSquashSingle(bytes)
                            : LegacyChunkPacket.canSquashBulk(bytes))) return true;
                } finally {
                    data.release();
                }
            }
        }
        return false;
    }
    /**
     * ReplayStudio's legacy PacketChunkData writer uses a VarInt for the compressed-data length
     * even on pre-1.8 packets. Minecraft 1.7.10 S21PacketChunkData expects a four-byte big-endian
     * int at that position. SquashFilter-generated chunk snapshots therefore need a tiny framing
     * correction before they are written back into a processed replay.
     *
     * Only packets synthesized by SquashFilter are passed through this method. Ordinary packets
     * copied from the original recording keep their original, already-valid 1.7.10 wire bytes.
     */
    private static Packet normalizeSynthesized1710ChunkPacket(Packet packet) throws IOException {
        if (packet.getType() != PacketType.ChunkData || packet.atLeast(ProtocolVersion.v1_8)) {
            return packet;
        }

        // A valid 1.7.10 big-endian chunk length always begins with 0 for realistic chunk sizes.
        // ReplayStudio's malformed VarInt begins immediately with its value. This also makes the
        // guard future-safe if the pinned ReplayStudio implementation is corrected later.
        try (Packet.Reader probe = packet.reader()) {
            probe.readInt();
            probe.readInt();
            probe.readBoolean();
            probe.readUnsignedShort();
            probe.readUnsignedShort();
            if (probe.readUnsignedByte() == 0) {
                return packet;
            }
        }

        int x;
        int z;
        boolean fullChunk;
        int chunkMask;
        int extendedChunkMask;
        int compressedLength;
        byte[] compressedData;

        try (Packet.Reader in = packet.reader()) {
            x = in.readInt();
            z = in.readInt();
            fullChunk = in.readBoolean();
            chunkMask = in.readUnsignedShort();
            extendedChunkMask = in.readUnsignedShort();
            compressedLength = in.readVarInt();
            if (compressedLength < 0) {
                throw new IOException("Negative ReplayStudio 1.7 chunk length: " + compressedLength);
            }
            compressedData = in.readBytes(compressedLength);
        }

        Packet fixed = new Packet(packet.getRegistry(), packet.getType());
        try (Packet.Writer out = fixed.overwrite()) {
            out.writeInt(x);
            out.writeInt(z);
            out.writeBoolean(fullChunk);
            out.writeShort(chunkMask);
            out.writeShort(extendedChunkMask);
            out.writeInt(compressedLength);
            out.writeBytes(compressedData);
        }

        packet.release();
        return fixed;
    }

}
