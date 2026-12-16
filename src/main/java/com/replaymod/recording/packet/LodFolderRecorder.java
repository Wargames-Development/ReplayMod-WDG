package com.replaymod.recording.packet;

import com.google.gson.Gson;
import com.replaymod.replay.compat.DistantHorizonsReplay;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Recording-local DH discovery. Slow filesystem calls never own the monitor or the packet writer. */
final class LodFolderRecorder {
    private final File instance;
    private final Consumer<byte[]> publish;
    private final Map<Integer, Probe> probes = new HashMap<>();
    private final Map<Integer, String> manifest = new HashMap<>();
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(16), task -> {
                Thread thread = new Thread(task, "ReplayMod-LOD-discovery");
                thread.setDaemon(true);
                return thread;
            });
    private boolean closed;

    LodFolderRecorder(File instance, Consumer<byte[]> publish) {
        this.instance = instance;
        this.publish = publish;
        worker.allowCoreThreadTimeOut(true);
    }

    synchronized void observe(int dimension, File folder) {
        if (worker.isShutdown()) return;
        Probe previous = probes.get(dimension);
        if (previous != null && previous.folder.equals(folder)
                && (!previous.failed || System.nanoTime() - previous.failedAt < TimeUnit.SECONDS.toNanos(5))) return;
        Probe probe = new Probe(folder);
        probes.put(dimension, probe);
        try {
            worker.execute(() -> validate(dimension, probe));
        } catch (RejectedExecutionException full) {
            // Retry next observation, never run disk work on the caller.
            probes.remove(dimension);
        }
    }

    private void validate(int dimension, Probe probe) {
        synchronized (this) {
            if (closed || probes.get(dimension) != probe) return;
        }
        String relative = null;
        try {
            if (probe.folder.isDirectory()) relative = DistantHorizonsReplay.relativeFolder(instance, probe.folder);
        } catch (IOException | SecurityException unavailable) {
            // The cache may still be appearing. Keep the last valid manifest.
        }
        // Only this serial worker touches the manifest. Keep JSON and class loading off the tick lock.
        byte[] update = null;
        if (relative != null && !relative.equals(manifest.get(dimension))) {
            Map<Integer, String> next = new HashMap<>(manifest);
            next.put(dimension, relative);
            update = new Gson().toJson(next).getBytes(StandardCharsets.UTF_8);
        }
        synchronized (this) {
            if (closed || probes.get(dimension) != probe) return;
            if (relative == null) {
                probe.failed = true;
                probe.failedAt = System.nanoTime();
            } else if (update != null) {
                manifest.put(dimension, relative);
                publish.accept(update);
            }
        }
    }

    void finish() {
        synchronized (this) {
            worker.shutdown();
        }
        try {
            worker.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            synchronized (this) {
                closed = true;
            }
            worker.shutdownNow();
        }
    }

    private static final class Probe {
        final File folder;
        boolean failed;
        long failedAt;

        Probe(File folder) {
            this.folder = folder;
        }
    }
}
