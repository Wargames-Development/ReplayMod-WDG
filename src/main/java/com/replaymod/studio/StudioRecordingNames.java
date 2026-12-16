package com.replaymod.studio;

import com.replaymod.core.utils.Utils;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.Minecraft;
import java.nio.file.Path;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;

public final class StudioRecordingNames extends StudioScreen {
    private static final int LIST_TOP = 31, ROW_HEIGHT = 22, INSET_X = 5;
    private final GuiScreen parent;
    private final List<Path> recordings;
    private final BiConsumer<Path, String> rename;
    private final Map<Path, String> drafts = new LinkedHashMap<>();
    private int offset, left, popupWidth, popupHeight, rows;
    private boolean scrolling;
    private final java.util.Set<Path> deleted = new java.util.HashSet<>();
    private final java.util.Set<Path> completed = new java.util.HashSet<>();
    public StudioRecordingNames(GuiScreen parent, List<Path> recordings, BiConsumer<Path, String> rename) {
        this.parent = parent; this.recordings = new java.util.ArrayList<>(recordings); this.rename = rename;
        for (Path path : recordings) drafts.put(path, defaultName(path));
    }
    private String defaultName(Path path) { return Utils.fileNameToReplayName(path.getFileName().toString()); }
    @Override protected StudioViewport createViewport() { return new StudioViewport(width, height, 960, 540, true); }
    public void addRecordings(List<Path> paths) {
        remember();
        for (Path path : paths) if (!drafts.containsKey(path)) { recordings.add(path); drafts.put(path, defaultName(path)); }
        initGui();
    }
    @Override protected void build() {
        rows = Math.min(recordings.size(), Math.max(1, (canvasHeight - 115) / ROW_HEIGHT));
        int numberWidth = fontRendererObj.getStringWidth(Integer.toString(recordings.size()));
        int textWidth = 0;
        for (Path path : recordings) textWidth = Math.max(textWidth, fontRendererObj.getStringWidth(defaultName(path)));
        int scrollWidth = recordings.size() > rows ? 8 : 0;
        popupWidth = Math.max(188, Math.min(244, textWidth + numberWidth + scrollWidth + 47));
        left = canvasWidth - popupWidth;
        popupHeight = LIST_TOP + rows * ROW_HEIGHT + 27;
        int textLeft = left + INSET_X + numberWidth + 4;
        int trashLeft = canvasWidth - INSET_X - scrollWidth - 22;
        offset = Math.max(0, Math.min(offset, recordings.size() - rows));
        for (int i = 0; i < rows; i++) {
            Path path = recordings.get(offset + i);
            int y = LIST_TOP + i * ROW_HEIGHT;
            GuiTextField field = field(textLeft, y + 1, trashLeft - textLeft - 3, drafts.get(path));
            field.setEnabled(!deleted.contains(path) && !completed.contains(path));
            GuiButton trash = new TrashButton(100 + offset + i, trashLeft, y, deleted.contains(path));
            trash.enabled = !completed.contains(path); buttonList.add(trash);
        }
        styledButton(4, left + INSET_X, popupHeight - 24, popupWidth - 2 * INSET_X, "Save all").highlight(true);
    }
    private void remember() { for (int i = 0; i < fields.size(); i++) drafts.put(recordings.get(offset + i), fields.get(i).getText().trim()); }
    @Override protected void beforeResize() { remember(); }
    @Override protected void drawContent(int x, int y, float partialTicks) {
        panel(left, 0, popupWidth + 1, popupHeight,
                recordings.size() == 1 ? "Recording saved" : recordings.size() + " recordings saved");
        for (int i = 0; i < rows; i++) {
            String number = Integer.toString(offset + i + 1);
            label(number, fields.get(i).xPosition - 4 - fontRendererObj.getStringWidth(number), LIST_TOP + i * ROW_HEIGHT + 6, ACCENT);
        }
        if (recordings.size() > rows) {
            int height = rows * ROW_HEIGHT, thumb = Math.max(16, height * rows / recordings.size());
            int thumbTop = LIST_TOP + (height - thumb) * offset / (recordings.size() - rows);
            drawRect(canvasWidth - 9, LIST_TOP, canvasWidth - 5, LIST_TOP + height, EDGE);
            drawRect(canvasWidth - 9, thumbTop, canvasWidth - 5, thumbTop + thumb, ACCENT);
        }
    }
    @Override protected void drawBackdrop(int x, int y, float partialTicks) {
        if (parent != null) {
            if (parent.width != width || parent.height != height) parent.setWorldAndResolution(mc, width, height);
            parent.drawScreen(x, y, partialTicks);
        }
    }
    @Override protected void drawMessage() {
        if (message.isEmpty()) return;
        List<String> lines = fontRendererObj.listFormattedStringToWidth(message, popupWidth - 2 * INSET_X);
        int count = Math.min(5, lines.size()), y = popupHeight + 5;
        drawRect(left, y - 4, canvasWidth + 1, y + count * 11 + 4, INSET);
        for (int i = 0; i < count; i++) label(lines.get(i), left + INSET_X, y + i * 11, WARNING);
    }
    @Override protected void mouseClicked(int x, int y, int button) {
        int lx = logicalX(x), ly = logicalY(y), select = -1;
        if (button == 0) for (int i = 0; i < fields.size(); i++) {
            GuiTextField field = fields.get(i);
            if (!field.isFocused() && hit(lx, ly, field.xPosition, field.yPosition, field.width, field.height)
                    && field.getText().equals(defaultName(recordings.get(offset + i)))) select = i;
        }
        super.mouseClicked(x, y, button);
        if (select >= 0 && select < fields.size()) {
            GuiTextField field = fields.get(select); field.setCursorPositionEnd(); field.setSelectionPos(0);
        }
    }
    @Override protected void scrolled(int x, int y, int amount) {
        if (hit(x, y, left, LIST_TOP, popupWidth, rows * ROW_HEIGHT)) scrollTo(offset + (amount > 0 ? -1 : 1));
    }
    private void scrollTo(int next) {
        remember(); offset = Math.max(0, Math.min(next, recordings.size() - rows)); initGui();
    }
    private void scrollAt(int y) {
        int height = rows * ROW_HEIGHT, thumb = Math.max(16, height * rows / Math.max(1, recordings.size()));
        double fraction = (y - LIST_TOP - thumb / 2.0) / Math.max(1, height - thumb);
        scrollTo((int) Math.round(fraction * (recordings.size() - rows)));
    }
    @Override protected void clicked(int x, int y, int button) {
        if (button == 0 && recordings.size() > rows && hit(x, y, canvasWidth - 11, LIST_TOP, 11, rows * ROW_HEIGHT)) { scrolling = true; scrollAt(y); }
    }
    @Override protected void dragged(int x, int y, int button) { if (scrolling) scrollAt(y); }
    @Override protected void released(int x, int y, int button) { scrolling = false; }
    @Override protected void cancelledDrag() { scrolling = false; }
    void saveAll() {
        remember();
        for (Map.Entry<Path, String> entry : drafts.entrySet()) if (!deleted.contains(entry.getKey())) {
            String text = entry.getValue();
            if (text.isEmpty() || text.contains("/") || text.contains("\\")) throw new IllegalArgumentException("Use nonempty recording names without folder separators, or use the trash icon.");
        }
        for (Map.Entry<Path, String> entry : drafts.entrySet()) if (!completed.contains(entry.getKey())) {
            rename.accept(entry.getKey(), deleted.contains(entry.getKey()) ? "" : entry.getValue()); completed.add(entry.getKey());
        }
    }
    @Override protected void activate(int id) {
        remember();
        if (id >= 100) {
            Path path = recordings.get(id - 100);
            if (!completed.contains(path) && !deleted.remove(path)) deleted.add(path);
            initGui();
        }
        if (id == 4) {
            saveAll(); escape();
        }
    }
    @Override protected void submit() { activate(4); }
    @Override protected void escape() { mc.displayGuiScreen(parent); }
    private static final class TrashButton extends GuiButton {
        private final boolean deleting;
        TrashButton(int id, int x, int y, boolean deleting) { super(id, x, y, 22, 20, deleting ? "Restore recording" : "Delete recording on save"); this.deleting = deleting; }
        @Override public void drawButton(Minecraft mc, int x, int y) {
            int color = enabled ? deleting ? DANGER : MUTED : StudioPalette.DISABLED;
            boolean hover = x >= xPosition && x < xPosition + width && y >= yPosition && y < yPosition + height;
            drawRect(xPosition, yPosition, xPosition + width, yPosition + height, hover ? StudioPalette.HOVER : BAR);
            int cx = xPosition + 7, cy = yPosition + 6;
            drawRect(cx + 2, cy - 2, cx + 6, cy - 1, color);
            drawRect(cx - 1, cy, cx + 9, cy + 1, color);
            drawRect(cx, cy + 2, cx + 1, cy + 9, color); drawRect(cx + 7, cy + 2, cx + 8, cy + 9, color);
            drawRect(cx, cy + 9, cx + 8, cy + 10, color);
        }
    }
}
