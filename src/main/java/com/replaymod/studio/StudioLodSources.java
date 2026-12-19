package com.replaymod.studio;

import com.google.gson.Gson;
import com.replaymod.core.ReplayMod;
import com.replaymod.replay.ReplayModReplay;
import com.replaymod.replay.compat.DistantHorizonsReplay;
import com.replaymod.replay.compat.LodCacheFolders;
import com.replaymod.replaystudio.replay.ReplayFile;
import com.replaymod.replaystudio.replay.ReplayMetaData;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Explicit terrain cache selection for a recording. */
public final class StudioLodSources extends StudioScreen {
    private final ReplayLibrary parent;
    private final File recording;
    private final List<CacheSource> candidates = new ArrayList<>();
    private final Map<Integer, String> selected;
    private final boolean singleplayer;
    private final String recordedSave;
    private int offset;

    private static final class CacheSource {
        final File folder;
        final int dimension;
        final String name;

        CacheSource(File folder, int dimension, String name) {
            this.folder = folder;
            this.dimension = dimension;
            this.name = name;
        }
    }

    public StudioLodSources(ReplayLibrary parent, File recording) throws IOException {
        this.parent = parent; this.recording = recording;
        ReplayMetaData metadata;
        ReplayFile file = ReplayMod.instance.openReplay(recording.toPath());
        try {
            metadata = file.getMetaData();
            selected = DistantHorizonsReplay.read(file);
        } finally {
            file.close();
        }
        singleplayer = metadata != null && metadata.isSingleplayer();
        recordedSave = singleplayer ? metadata.getServerName() : null;
        File instance = ReplayMod.instance.getMinecraft().mcDataDir;
        if (singleplayer) {
            for (File save : LodCacheFolders.singleplayerSaves(new File(instance, "saves"))) {
                for (Map.Entry<Integer, File> cache : LodCacheFolders.singleplayerCaches(save).entrySet()) {
                    candidates.add(new CacheSource(cache.getValue(), cache.getKey(), save.getName()));
                }
            }
        } else {
            for (File folder : LodCacheFolders.candidates(new File(instance, "Distant_Horizons_server_data"))) {
                Integer dimension = LodCacheFolders.dimension(folder);
                if (dimension != null) {
                    candidates.add(new CacheSource(folder, dimension, folder.getParentFile().getName() + " / " + folder.getName()));
                }
            }
        }
    }
    @Override protected void build() {
        button(1, 36, 450, 120, "Previous"); button(2, 166, 450, 120, "Next");
        button(3, 36, 488, 180, "Back to library"); styledButton(4, 594, 488, 330, "Save LOD source + open replay").highlight(true);
        if (selected.isEmpty() && cpw.mods.fml.common.Loader.isModLoaded("hbm"))
            button(5, 230, 488, 350, "Open without linking a cache (NTM Space)");
    }
    @Override protected void drawContent(int x, int y, float partialTicks) {
        drawRect(0, 0, 960, 540, BACKGROUND);
        panel(16, 16, 928, 504, "Distant Horizons terrain source");
        label(recording.getName(), 36, 48, TEXT);
        String instructions = singleplayer
                ? "Choose the save used for this recording to link all of its available dimensions."
                : "Choose the real world's LOD cache for each dimension. Never combine caches from different worlds.";
        label(instructions, 36, 72, MUTED);
        label("The replay reads this cache. Terrain updates are disabled; cached LODs are not embedded in the recording.", 36, 90, MUTED);
        for (int row = 0; row < 10 && offset + row < candidates.size(); row++) {
            CacheSource source = candidates.get(offset + row); int top = 122 + row * 30;
            boolean chosen = source.folder.equals(new File(mc.mcDataDir, selected.getOrDefault(source.dimension, "")));
            row(36, top, 888, 28, row, chosen, hit(x, y, 36, top, 888, 28));
            String title = "Dim " + source.dimension + " | " + source.name;
            label(fontRendererObj.trimStringToWidth((chosen ? "[Selected] " : "") + title, 860), 44, top + 3, TEXT);
            File db = new File(source.folder, "DistantHorizons.sqlite");
            label(String.format(Locale.ROOT, "%,d MB | Modified %s", db.length() / 1024 / 1024, new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date(db.lastModified()))), 44, top + 16, MUTED);
        }
        if (candidates.isEmpty()) {
            String type = singleplayer ? "singleplayer" : "server";
            label("No " + type + " LOD caches found. Visit the world with Distant Horizons enabled first.", 36, 140, TEXT);
        }
        if (recordedSave != null && !recordedSave.isEmpty()) {
            label(fontRendererObj.trimStringToWidth("Recorded save | " + recordedSave, 620), 300, 456, MUTED);
        } else if (!singleplayer) {
            label("If several world IDs exist, choose the one for the recorded world. File size alone does not identify a world.", 300, 456, MUTED);
        }
    }
    @Override protected void clicked(int x, int y, int button) {
        if (button != 0 || !hit(x, y, 36, 122, 888, 300)) return;
        int index = offset + (y - 122) / 30;
        if (index < candidates.size()) {
            CacheSource source = candidates.get(index);
            try {
                if (singleplayer) {
                    Map<Integer, String> saveSources = new HashMap<>();
                    for (CacheSource entry : candidates) {
                        if (entry.name.equals(source.name)) {
                            saveSources.put(entry.dimension, DistantHorizonsReplay.relativeFolder(entry.folder));
                        }
                    }
                    selected.clear();
                    selected.putAll(saveSources);
                } else {
                    selected.put(source.dimension, DistantHorizonsReplay.relativeFolder(source.folder));
                }
            } catch (IOException error) {
                throw new IllegalArgumentException(error.getMessage());
            }
        }
    }
    @Override protected void activate(int id) {
        if (id == 1) offset = Math.max(0, offset - 10);
        if (id == 2) offset = Math.min(Math.max(0, candidates.size() - 10), offset + 10);
        if (id == 3) escape();
        if (id == 5) {
            try { ReplayModReplay.instance.startReplay(recording); }
            catch (IOException error) { throw new IllegalStateException("Could not open replay: " + error.getMessage(), error); }
        }
        if (id == 4) {
            if (selected.isEmpty()) throw new IllegalArgumentException("Select the recorded world's LOD cache before opening.");
            try {
                for (String relative : selected.values()) DistantHorizonsReplay.resolve(relative);
                ReplayFile file = ReplayMod.instance.openReplay(recording.toPath());
                try {
                    try (OutputStream out = file.write(DistantHorizonsReplay.MANIFEST)) { out.write(new Gson().toJson(selected).getBytes(StandardCharsets.UTF_8)); }
                    file.save();
                } finally { file.close(); }
                ReplayModReplay.instance.startReplay(recording);
            } catch (IOException error) { throw new IllegalStateException("Could not save/open LOD source: " + error.getMessage(), error); }
        }
    }
    @Override protected void escape() { mc.displayGuiScreen(parent); }
}
