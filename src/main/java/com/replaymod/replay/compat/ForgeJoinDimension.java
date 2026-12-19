package com.replaymod.replay.compat;

import net.minecraft.network.play.server.S3FPacketCustomPayload;

import java.nio.ByteBuffer;

/** Forge 1.7.10 carries the full login dimension in ServerHello, before the byte-sized JoinGame. */
public final class ForgeJoinDimension {
    private ForgeJoinDimension() {}

    public static Integer read(S3FPacketCustomPayload packet) {
        if (!"FML|HS".equals(packet.func_149169_c())) return null;
        return read(packet.func_149168_d(), 0);
    }

    private static Integer read(byte[] bytes, int offset) {
        // Discriminator 0, protocol 2 or newer. Mod packs can append more handshake data.
        if (bytes == null || bytes.length - offset < 6 || bytes[offset] != 0 || bytes[offset + 1] < 2) return null;
        return ByteBuffer.wrap(bytes).getInt(offset + 2);
    }

    /** Read an S3F from recording.tmcpr without decoding a mod pack's other payloads. */
    static Integer readFramed(byte[] p) {
        if (p.length < 16 || p[0] != 0x3f || p[1] != 6 || p[2] != 'F' || p[3] != 'M'
                || p[4] != 'L' || p[5] != '|' || p[6] != 'H' || p[7] != 'S') return null;
        int length = (p[8] & 127) << 8 | (p[9] & 255);
        int offset = 10;
        if (p[8] < 0) length |= (p[offset++] & 255) << 15; // Forge VarShort
        return length == p.length - offset ? read(p, offset) : null;
    }

    public static int resolve(Integer override, int joinDimension, int gameMode, int maxPlayers) {
        // Same zero sentinel as NetworkDispatcher.getOverrideDimension.
        if (override == null || override == 0) return joinDimension;

        // Old WorldSnapshot joins (Adventure, zero slots) reused the original
        // ServerHello even after a transfer. Only recover vanilla dimensions
        // when the login ID cannot have produced the snapshot's signed byte.
        // A matching byte, even zero, may belong to a full-width planet ID.
        if (gameMode == 2 && maxPlayers == 0 && joinDimension >= -1 && joinDimension <= 1
                && override.byteValue() != joinDimension) {
            return joinDimension;
        }
        return override;
    }

    public static S3FPacketCustomPayload forSnapshot(S3FPacketCustomPayload hello, int dimension) {
        byte[] copy = hello.func_149168_d().clone();
        ByteBuffer.wrap(copy).putInt(2, dimension);
        return new S3FPacketCustomPayload("FML|HS", copy);
    }
}
