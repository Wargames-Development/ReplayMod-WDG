package com.replaymod.studio;

import com.replaymod.core.ReplayMod;
import com.replaymod.core.versions.MCVer;
import com.replaymod.replay.ReplayModReplay;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public final class ReplayLibrary extends StudioScreen {
    private static final int LIST_LEFT = 12, LIST_TOP = 82, ROW_HEIGHT = 24, TOOLBAR_TOP = 34;
    private static final long DOUBLE_CLICK_NANOS = 500_000_000L;
    private static final String[] UP = {"    #    ", "   ###   ", "  ## ##  ", " ##   ## ", "    #    ", "    #    ", "    #    ", "    #    ", "    #    "};
    private static final String[] REFRESH = {"  ###  # ", " #    ## ", "#    ### ", "#   #### ", "#       #", "        #", "       # ", "  #####  "};
    private static final String[] SEARCH = {"  ###    ", " #   #   ", "#     #  ", "#     #  ", "#     #  ", " #   #   ", "  #####  ", "       # ", "        #"};
    private final GuiScreen parent;
    private final SimpleDateFormat modified = new SimpleDateFormat("MMM d, HH:mm", Locale.ROOT);
    private File folder, selected;
    private List<File> files = Collections.emptyList();
    private GuiTextField filter, name;
    private String query = "";
    private int offset;
    private int actionLeft, listWidth, rows, footer, searchLeft;
    private File lastClicked;
    private long lastClickTime;
    public ReplayLibrary(GuiScreen parent) { this.parent = parent; }
    @Override protected StudioViewport createViewport() { return new StudioViewport(width, height, 960, 540, true); }
    @Override protected void beforeResize() { if (filter != null) query = filter.getText(); }
    @Override protected void build() {
        actionLeft = canvasWidth - 310; listWidth = actionLeft - LIST_LEFT - 12;
        footer = canvasHeight - 32; rows = Math.max(1, (footer - LIST_TOP - 8) / ROW_HEIGHT);
        searchLeft = canvasWidth - 282;
        if (folder == null) {
            try { folder = ReplayMod.instance.getReplayFolder().toFile(); }
            catch (IOException failure) { message = failure.getMessage(); return; }
        }
        filter = field(searchLeft, TOOLBAR_TOP, 250, query, "Search recordings");
        filter.height = 20;
        name = field(actionLeft, 88, 298, selected == null ? "" : selected.getName());
        name.height = 20;
        styledButton(2, LIST_LEFT, TOOLBAR_TOP, 20, "Up folder").icon(UP);
        styledButton(3, LIST_LEFT + 24, TOOLBAR_TOP, 20, "Refresh").icon(REFRESH);
        styledButton(1, searchLeft + filter.width, TOOLBAR_TOP, 20, "Search").icon(SEARCH);
        styledButton(4, actionLeft, 116, 298, "Open").highlight(true);
        button(5, actionLeft, 146, 298, "Rename selected [F2]");
        button(6, actionLeft, 176, 298, "Open recordings folder");
        button(7, actionLeft, 206, 298, "Replay settings");
        button(11, actionLeft, 246, 298, "Trim / split into edited copy");
        button(13, actionLeft, 276, 298, "Distant Horizons terrain source...");
        styledButton(12, actionLeft, 306, 298, "Delete").danger();
        button(8, LIST_LEFT, footer, 100, "Previous"); button(9, LIST_LEFT + 110, footer, 100, "Next");
        button(10, canvasWidth - 112, footer, 100, "Back");
        refresh();
    }
    private void refresh() {
        lastClicked = null;
        query = filter.getText();
        File[] entries = folder.listFiles(file -> file.isDirectory() || file.getName().toLowerCase(Locale.ROOT).endsWith(".mcpr"));
        files = entries == null ? Collections.emptyList() : Arrays.stream(entries)
                .filter(file -> file.getName().toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))
                .sorted((a, b) -> a.isDirectory() != b.isDirectory() ? (a.isDirectory() ? -1 : 1) : Long.compare(b.lastModified(), a.lastModified()))
                .collect(Collectors.toList());
        offset = Math.min(offset, Math.max(0, files.size() - 1));
    }
    public void refreshFiles() { if (filter != null) refresh(); }
    @Override protected void drawContent(int x, int y, float partialTicks) {
        panel(0, 0, canvasWidth + 1, canvasHeight + 1, "Replay library");
        drawRect(0, 28, canvasWidth + 1, 60, BAR);
        String path = folder == null ? "No replay folder" : folder.getAbsolutePath();
        int pathLeft = LIST_LEFT + 52;
        drawRect(pathLeft, TOOLBAR_TOP, searchLeft - 8, TOOLBAR_TOP + 20, INSET);
        label(fontRendererObj.trimStringToWidth(path, searchLeft - pathLeft - 20), pathLeft + 6, TOOLBAR_TOP + 6, MUTED);
        drawRect(actionLeft - 6, 60, actionLeft - 5, footer - 4, EDGE);
        section("Selected name", actionLeft, 62, 298);
        drawRect(LIST_LEFT, 62, LIST_LEFT + listWidth, LIST_TOP, BAR);
        label("Name", LIST_LEFT + 24, 67, MUTED);
        int dateColumn = LIST_LEFT + listWidth - 116;
        label("Modified", dateColumn, 67, MUTED);
        for (int i = 0; i < rows && offset + i < files.size(); i++) {
            File file = files.get(offset + i);
            int top = LIST_TOP + i * ROW_HEIGHT;
            row(LIST_LEFT, top, listWidth, ROW_HEIGHT - 2, i, file.equals(selected), hit(x, y, LIST_LEFT, top, listWidth, ROW_HEIGHT - 2));
            drawFileIcon(LIST_LEFT + 8, top + 6, file.isDirectory());
            label(fontRendererObj.trimStringToWidth(file.getName(), dateColumn - LIST_LEFT - 36), LIST_LEFT + 24, top + 7, TEXT);
            label(modified.format(new Date(file.lastModified())), dateColumn, top + 7, MUTED);
        }
        if (files.isEmpty()) label("No recordings match. Make a recording first or choose another folder.", LIST_LEFT + 8, LIST_TOP + 8, MUTED);
        else label((offset + 1) + " to " + Math.min(files.size(), offset + rows) + " of " + files.size(), 250, footer + 6, MUTED);
    }
    private void drawFileIcon(int x, int y, boolean folder) {
        drawRect(x, y + 1, x + 10, y + 10, folder ? WARNING : ACCENT);
        if (folder) {
            drawRect(x, y, x + 4, y + 1, WARNING);
        } else {
            drawRect(x + 3, y + 3, x + 7, y + 8, INSET);
        }
    }
    @Override protected void clicked(int x, int y, int button) {
        if (button != 0 || !hit(x, y, LIST_LEFT, LIST_TOP, listWidth, rows * ROW_HEIGHT)) {
            lastClicked = null;
            return;
        }
        int index = offset + (y - LIST_TOP) / ROW_HEIGHT;
        if (index >= files.size()) { lastClicked = null; return; }
        selected = files.get(index);
        name.setText(selected.getName());
        long now = System.nanoTime();
        if (selected.equals(lastClicked) && now - lastClickTime <= DOUBLE_CLICK_NANOS) {
            message = "";
            activate(4);
        } else {
            lastClicked = selected;
            lastClickTime = now;
        }
    }
    @Override protected void activate(int id) {
        lastClicked = null;
        switch (id) {
            case 1: offset = 0; refresh(); break;
            case 2: if (folder.getParentFile() != null) { folder = folder.getParentFile(); selected = null; name.setText(""); offset = 0; refresh(); } break;
            case 3: refresh(); break;
            case 4:
                if (selected == null) throw new IllegalArgumentException("Select a recording first.");
                if (selected.isDirectory()) { folder = selected; selected = null; name.setText(""); offset = 0; refresh(); break; }
                if (ReplayModReplay.instance.getReplayHandler() != null && !com.replaymod.render.ReplayModRender.instance.getRenderQueue().isEmpty()) throw new IllegalArgumentException("Finish or remove queued exports before changing recordings.");
                try {
                    if (ReplayModReplay.instance.getReplayHandler() != null) ReplayModReplay.instance.getReplayHandler().endReplay();
                    if (com.replaymod.replay.compat.DistantHorizonsReplay.available()) {
                        com.replaymod.replaystudio.replay.ReplayFile checking = ReplayMod.instance.openReplay(selected.toPath());
                        boolean needsSource;
                        try { needsSource = com.replaymod.replay.compat.DistantHorizonsReplay.read(checking).isEmpty(); }
                        finally { checking.close(); }
                        if (needsSource) { mc.displayGuiScreen(new StudioLodSources(this, selected)); break; }
                    }
                    ReplayModReplay.instance.startReplay(selected);
                } catch (IOException failure) { throw new IllegalStateException("Could not open replay: " + failure.getMessage(), failure); }
                break;
            case 5:
                if (selected == null) throw new IllegalArgumentException("Select a recording first.");
                if (ReplayModReplay.instance.getReplayHandler() != null) throw new IllegalArgumentException("Save and exit the current replay before renaming recordings.");
                String newName = name.getText().trim();
                if (newName.isEmpty() || newName.contains("/") || newName.contains("\\") || newName.equals(".") || newName.equals("..")) throw new IllegalArgumentException("Enter a filename without folder separators.");
                if (!selected.isDirectory() && !newName.endsWith(".mcpr")) newName += ".mcpr";
                try { Files.move(selected.toPath(), new File(folder, newName).toPath()); }
                catch (IOException failure) { throw new IllegalArgumentException("Rename failed: " + failure.getMessage()); }
                selected = null;
                name.setText("");
                name.setFocused(false);
                refresh();
                break;
            case 6: MCVer.openFile(folder); break;
            case 7: mc.displayGuiScreen(new StudioSettings(this, ReplayMod.instance.getSettingsRegistry())); break;
            case 8: offset = Math.max(0, offset - rows); break;
            case 9: offset = Math.min(Math.max(0, files.size() - 1), offset + rows); break;
            case 10: escape(); break;
            case 11:
                if (selected == null || !selected.isFile()) throw new IllegalArgumentException("Select a recording first.");
                if (ReplayModReplay.instance.getReplayHandler() != null) throw new IllegalArgumentException("Save and exit the current replay before trimming recordings.");
                try { mc.displayGuiScreen(new StudioReplayTrim(this, selected)); }
                catch (IOException failure) { throw new IllegalStateException("Could not read recording: " + failure.getMessage(), failure); }
                break;
            case 12:
                if (selected == null || !selected.isFile()) throw new IllegalArgumentException("Select a recording first.");
                if (ReplayModReplay.instance.getReplayHandler() != null) throw new IllegalArgumentException("Save and exit the current replay before deleting recordings.");
                File deleting = selected;
                mc.displayGuiScreen(new StudioConfirm(this, "Delete recording", Arrays.asList("Permanently delete this recording?", deleting.getName()), "Delete recording", () -> {
                    try { Files.delete(deleting.toPath()); selected = null; refresh(); }
                    catch (IOException failure) { message = "Could not delete recording: " + failure.getMessage(); }
                }));
                break;
            case 13:
                if (selected == null || !selected.isFile()) throw new IllegalArgumentException("Select a recording first.");
                if (ReplayModReplay.instance.getReplayHandler() != null) throw new IllegalArgumentException("Save and exit the replay before changing its LOD terrain source.");
                if (!com.replaymod.replay.compat.DistantHorizonsReplay.available()) throw new IllegalArgumentException("Distant Horizons is not installed.");
                try { mc.displayGuiScreen(new StudioLodSources(this, selected)); }
                catch (IOException error) { throw new IllegalStateException(error.getMessage(), error); }
                break;
            default: break;
        }
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_F2 && selected != null) {
            lastClicked = null;
            filter.setFocused(false);
            name.setFocused(true);
            name.setCursorPositionEnd();
            name.setSelectionPos(0);
            return;
        }
        super.keyTyped(character, key);
    }
    @Override protected void submit() {
        if (filter != null) activate(filter.isFocused() ? 1 : name.isFocused() ? 5 : 4);
    }
    @Override protected void escape() { mc.displayGuiScreen(parent); }
}
