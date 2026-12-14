package com.replaymod.replay;

import com.google.common.collect.ArrayListMultimap;
import cpw.mods.fml.common.event.FMLMissingMappingsEvent;
import cpw.mods.fml.common.event.FMLMissingMappingsEvent.Action;
import cpw.mods.fml.common.event.FMLMissingMappingsEvent.MissingMapping;
import cpw.mods.fml.common.network.handshake.FMLHandshakeMessage;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.Test;

import static com.replaymod.replay.ReplayModListHandler.differsOnlyByBuild;
import static org.junit.Assert.*;

public class ReplayModListHandlerTest {
    private static void replayMappings(MissingMapping... mappings) {
        ArrayListMultimap<String, MissingMapping> missing = ArrayListMultimap.create();
        for (MissingMapping mapping : mappings) missing.put("example", mapping);
        EmbeddedChannel channel = new EmbeddedChannel(new ReplayModListHandler(), new ChannelInboundHandlerAdapter() {
            @Override
            public void channelRead(ChannelHandlerContext ctx, Object msg) {
                ReplayModListHandler.handleMissingMappings(new FMLMissingMappingsEvent(missing));
            }
        });
        channel.writeInbound(new FMLHandshakeMessage.ModIdData());
        channel.finish();
    }

    @Test
    public void toleratesRemovedItemsOnlyDuringReplayRegistryHandshake() {
        MissingMapping first = new MissingMapping("\2flansmod:adrenaline", 4859);
        MissingMapping second = new MissingMapping("\2flansmod:epipen2", 4695);
        MissingMapping block = new MissingMapping("\1example:block", 100);
        MissingMapping itemBlock = new MissingMapping("\2example:block", 100);
        MissingMapping rejected = new MissingMapping("\2example:required", 5000);
        rejected.fail();
        replayMappings(first, second, block, itemBlock, rejected);
        assertEquals(Action.IGNORE, first.getAction());
        assertEquals(Action.IGNORE, second.getAction());
        assertEquals(Action.DEFAULT, block.getAction());
        assertEquals(Action.DEFAULT, itemBlock.getAction());
        assertEquals(Action.FAIL, rejected.getAction());

        ArrayListMultimap<String, MissingMapping> live = ArrayListMultimap.create();
        MissingMapping item = new MissingMapping("\2flansmod:adrenaline", 4859);
        live.put("flansmod", item);
        ReplayModListHandler.handleMissingMappings(new FMLMissingMappingsEvent(live));
        assertEquals(Action.DEFAULT, item.getAction());
    }

    @Test
    public void leavesLargeRegistryChangesToForge() {
        MissingMapping[] items = new MissingMapping[17];
        for (int i = 0; i < items.length; i++) items[i] = new MissingMapping("\2example:item" + i, 5000 + i);
        replayMappings(items);
        for (MissingMapping item : items) assertEquals(Action.DEFAULT, item.getAction());
    }

    @Test
    public void acceptsOnlyNumericBuildChangesOnTheSameRelease() {
        assertTrue(differsOnlyByBuild("2.0.0_X375", "2.0.0_X377"));
        assertTrue(differsOnlyByBuild("2.5.2-WDG_X100", "2.5.2-WDG_X99"));
        assertFalse(differsOnlyByBuild("2.0.0_X375", "2.0.1_X377"));
        assertFalse(differsOnlyByBuild("2.0.0_X375", "2.0.0_X375"));
        assertFalse(differsOnlyByBuild("2.0.0", "2.0.0_X377"));
        assertFalse(differsOnlyByBuild("2.0.0_X375", "2.0.0_X377-beta"));
        assertFalse(differsOnlyByBuild("2.0.0_X375", null));
    }
}
