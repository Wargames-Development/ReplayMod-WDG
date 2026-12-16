package com.replaymod.recording.packet;

import com.google.gson.Gson;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class LodFolderRecorderTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test(timeout = 10000) public void blockedProbeDoesNotBlockTicksOrReplaceANewerFolder() throws Exception {
        File root = temp.getRoot();
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        File slow = new File(temp.newFolder("saves", "old").getPath()) {
            @Override public boolean isDirectory() {
                calls.incrementAndGet();
                entered.countDown();
                try { return release.await(6, TimeUnit.SECONDS); }
                catch (InterruptedException interrupted) { return false; }
            }
        };
        List<byte[]> writes = new ArrayList<>();
        LodFolderRecorder recorder = new LodFolderRecorder(root, writes::add);
        try {
            recorder.observe(0, slow);
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            for (int i = 0; i < 100; i++) recorder.observe(0, slow);
            recorder.observe(0, temp.newFolder("saves", "new"));
            recorder.observe(-1, temp.newFolder("Distant_Horizons_server_data", "other"));
        } finally {
            release.countDown();
            recorder.finish();
        }
        assertEquals(1, calls.get());
        assertEquals(2, writes.size());
        Map<?, ?> result = new Gson().fromJson(new String(writes.get(1), StandardCharsets.UTF_8), Map.class);
        assertEquals(new File("saves", "new").getPath(), result.get("0"));
        assertEquals(new File("Distant_Horizons_server_data", "other").getPath(), result.get("-1"));
    }

    @Test public void successfulProbeIsCachedAndUnsafeOrMissingPathsStayOut() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        File folder = new File(temp.newFolder("saves", "world").getPath()) {
            @Override public boolean isDirectory() { calls.incrementAndGet(); return super.isDirectory(); }
        };
        CountDownLatch saved = new CountDownLatch(1);
        List<byte[]> writes = new ArrayList<>();
        LodFolderRecorder recorder = new LodFolderRecorder(temp.getRoot(), bytes -> {
            writes.add(bytes);
            saved.countDown();
        });
        try {
            recorder.observe(0, folder);
            assertTrue(saved.await(3, TimeUnit.SECONDS));
            for (int i = 0; i < 100; i++) recorder.observe(0, folder);
            recorder.observe(1, temp.newFolder("untrusted"));
            recorder.observe(2, new File(temp.getRoot(), "saves/missing"));
        } finally {
            recorder.finish();
        }
        recorder.observe(3, folder);
        assertEquals(1, calls.get());
        assertEquals(1, writes.size());
    }
}