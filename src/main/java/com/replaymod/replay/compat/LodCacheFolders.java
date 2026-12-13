package com.replaymod.replay.compat;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Locates DH caches in multiplayer cache folders and singleplayer saves. */
public final class LodCacheFolders {
    private LodCacheFolders() { }

    public static String key(File folder) {
        File marker = new File(folder, ".dh-level-key");
        String key = folder.getName();
        if (marker.exists()) {
            // A bad sidecar must not silently fall back to a potentially different folder identity.
            try (InputStream input = new FileInputStream(marker)) {
                byte[] bytes = new byte[512];
                int length = 0, count;
                while (length < bytes.length && (count = input.read(bytes, length, bytes.length - length)) != -1) length += count;
                if (input.read() != -1) return null;
                key = new String(bytes, 0, length, StandardCharsets.UTF_8).trim();
            } catch (IOException unreadable) { return null; }
        }
        return key.matches("[a-zA-Z0-9_@:-]{1,150}") ? key.replace(":", "@@") : null;
    }

    public static Integer dimension(File folder) {
        String key = key(folder);
        if (key == null) return null;
        int separator = key.lastIndexOf("@@");
        if (separator < 0) return null;
        try { return Integer.parseInt(key.substring(separator + 2)); }
        catch (NumberFormatException invalid) { return null; }
    }

    public static List<File> candidates(File root) {
        List<File> result = new ArrayList<>();
        File[] servers = root.listFiles(File::isDirectory);
        if (servers != null) for (File server : servers) {
            if (server.getName().equals("REPLAY") || server.getName().startsWith("ReplayModReplay")) continue;
            File[] levels = server.listFiles(File::isDirectory);
            if (levels != null) for (File level : levels) {
                if (new File(level, "DistantHorizons.sqlite").isFile() && dimension(level) != null) result.add(level);
            }
        }
        result.sort(Comparator.comparing(File::getPath));
        return result;
    }

    public static List<File> singleplayerSaves(File root) {
        File[] saves = root.listFiles(File::isDirectory);
        if (saves == null) return Collections.emptyList();
        Arrays.sort(saves, Comparator.comparing(File::getName));
        return Arrays.asList(saves);
    }

    public static Map<Integer, File> matchSingleplayer(File root, String saveName) {
        for (File save : singleplayerSaves(root)) {
            if (save.getName().equals(saveName)) return singleplayerCaches(save);
        }
        return Collections.emptyMap();
    }

    public static Map<Integer, File> singleplayerCaches(File save) {
        Map<Integer, File> result = new LinkedHashMap<>();
        addSingleplayerCache(result, 0, save);
        File[] dimensions = save.listFiles(folder -> folder.isDirectory() && folder.getName().startsWith("DIM"));
        if (dimensions == null) return result;
        Arrays.sort(dimensions, Comparator.comparing(File::getName));
        for (File dimension : dimensions) {
            String name = dimension.getName();
            int id;
            try {
                id = Integer.parseInt(name.substring(3));
            } catch (NumberFormatException invalid) {
                continue;
            }
            if (id != 0 && name.equals("DIM" + id)) addSingleplayerCache(result, id, dimension);
        }
        return result;
    }

    private static void addSingleplayerCache(Map<Integer, File> result, int dimension, File chunkSave) {
        File data = new File(chunkSave, "data");
        if (new File(data, "DistantHorizons.sqlite").isFile()) result.put(dimension, data);
    }

    public static Map<Integer, File> match(File root, Map<Integer, Set<String>> identities) {
        Map<Integer, File> result = new HashMap<>();
        List<File> candidates = candidates(root);
        for (Map.Entry<Integer, Set<String>> identity : identities.entrySet()) {
            if (identity.getValue().size() != 1) continue;
            String key = identity.getValue().iterator().next();
            File match = null;
            for (File folder : candidates) if (key.equals(key(folder))) {
                if (match != null) { match = null; break; } // Duplicate identities still require an explicit choice.
                match = folder;
            }
            if (match != null) result.put(identity.getKey(), match);
        }
        return result;
    }
}
