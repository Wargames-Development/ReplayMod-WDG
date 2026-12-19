package com.replaymod.studio;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

/** Native input and drawing shared by the replay editing screens. */
public abstract class StudioScreen extends GuiScreen {
    protected static final int PANEL = StudioPalette.SURFACE, EDGE = StudioPalette.EDGE;
    protected static final int ACCENT = StudioPalette.ACCENT, TEXT = StudioPalette.TEXT, MUTED = StudioPalette.MUTED;
    protected static final int BACKGROUND = StudioPalette.BACKGROUND, INSET = StudioPalette.INSET;
    protected static final int BAR = StudioPalette.BAR, ACTION = StudioPalette.ACTION;
    protected static final int WARNING = StudioPalette.WARNING, DANGER = StudioPalette.DANGER;
    protected static final int SCRIM = 0xD0151419;
    protected final List<GuiTextField> fields = new ArrayList<>();
    protected int canvasWidth = 960, canvasHeight = 540;
    private StudioViewport viewport;
    private int heldCanvasButton = -1, lastDragX, lastDragY;
    private Object hoverControl;
    private long hoverSince;
    protected String message = "";

    @Override public boolean doesGuiPauseGame() { return false; }
    @Override public void setWorldAndResolution(Minecraft minecraft, int width, int height) {
        if (viewport != null) beforeResize();
        super.setWorldAndResolution(minecraft, width, height);
    }
    protected void beforeResize() { }
    protected StudioViewport createViewport() { return new StudioViewport(width, height, canvasWidth, canvasHeight); }
    @Override public void initGui() {
        buttonList.clear();
        fields.clear();
        hoverControl = null;
        viewport = createViewport();
        canvasWidth = viewport.canvasWidth; canvasHeight = viewport.canvasHeight;
        Keyboard.enableRepeatEvents(true);
        build();
    }
    protected abstract void build();
    protected abstract void drawContent(int x, int y, float partialTicks);
    protected void activate(int id) { }
    protected void submit() { }
    protected void escape() { mc.displayGuiScreen(null); }
    protected void clicked(int x, int y, int button) { }
    protected void dragged(int x, int y, int button) { }
    protected void released(int x, int y, int button) { }
    protected void cancelledDrag() { }
    protected void scrolled(int x, int y, int amount) { }

    @Override public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int x = Mouse.getEventX() * width / mc.displayWidth;
            int y = height - Mouse.getEventY() * height / mc.displayHeight - 1;
            attempt(() -> scrolled(logicalX(x), logicalY(y), wheel));
        }
    }

    protected int logicalX(int x) { return viewport.logicalX(x); }
    protected int logicalY(int y) { return viewport.logicalY(y); }
    @Override public final void drawScreen(int x, int y, float partialTicks) {
        if (this instanceof CinematicEditor && StudioPreview.isCapturing()) return;
        // Minecraft dispatches held-button events at game-tick frequency. Keep
        // editor drags in step with displayed frames even when replay time is paused.
        if (heldCanvasButton >= 0 && Mouse.isCreated()) {
            if (Mouse.isButtonDown(heldCanvasButton)) dragCanvas(logicalX(x), logicalY(y), heldCanvasButton);
            else finishCanvasDrag(logicalX(x), logicalY(y), heldCanvasButton);
        }
        GL11.glColor4f(1, 1, 1, 1);
        drawBackdrop(x, y, partialTicks);
        GL11.glPushMatrix();
        GL11.glTranslatef(viewport.x, viewport.y, 0);
        GL11.glScalef(viewport.scale, viewport.scale, 1);
        try {
            drawContent(logicalX(x), logicalY(y), partialTicks);
            super.drawScreen(logicalX(x), logicalY(y), partialTicks);
            for (GuiTextField field : fields) field.drawTextBox();
            drawMessage();
            drawHelp(logicalX(x), logicalY(y));
        } finally { GL11.glPopMatrix(); }
    }
    protected void drawBackdrop(int x, int y, float partialTicks) { }
    protected void drawMessage() {
        if (message.isEmpty()) return;
        int left = viewport.left;
        List<String> lines = fontRendererObj.listFormattedStringToWidth(message, canvasWidth - left - 40);
        int count = Math.min(3, lines.size()), top = canvasHeight - count * 11 - 8;
        drawRect(left + 10, top - 4, canvasWidth - 10, canvasHeight - 3, PANEL);
        drawRect(left + 10, top - 4, left + 12, canvasHeight - 3, WARNING);
        for (int i = 0; i < count; i++) label(lines.get(i), left + 20, top + i * 11, WARNING);
    }
    // Resolve help using the same logical coordinates as clicks, including
    // disabled controls so their requirements can still be explained.
    String hoverHelp(int x, int y, long now) {
        Object control = null;
        String help = null;
        if (heldCanvasButton < 0) {
            for (Object value : buttonList) {
                GuiButton button = (GuiButton) value;
                if (button.visible && hit(x, y, button.xPosition, button.yPosition, button.width, button.height)) {
                    control = button;
                    help = buttonHelp(button);
                    break;
                }
            }
            if (control == null) for (int i = 0; i < fields.size(); i++) {
                GuiTextField field = fields.get(i);
                if (hit(x, y, field.xPosition, field.yPosition, field.width, field.height)) {
                    String description = fieldHelp(i);
                    if (description != null) { control = field; help = description; break; }
                }
            }
        }
        if (control != hoverControl) { hoverControl = control; hoverSince = now; }
        return control != null && now - hoverSince >= 500 ? help : null;
    }
    protected String buttonHelp(GuiButton button) {
        return button.displayString + "\n" + StudioHelp.button(getClass().getSimpleName(), button.id, button.displayString);
    }
    protected String fieldHelp(int index) { return StudioHelp.field(getClass().getSimpleName(), index); }
    private void drawHelp(int x, int y) {
        String help = hoverHelp(x, y, System.nanoTime() / 1000000);
        if (help == null) return;
        List<String> lines = new ArrayList<>();
        for (String paragraph : help.split("\n")) lines.addAll(fontRendererObj.listFormattedStringToWidth(paragraph, Math.min(300, canvasWidth - 32)));
        int textWidth = 0;
        for (String line : lines) textWidth = Math.max(textWidth, fontRendererObj.getStringWidth(line));
        int[] box = StudioHelp.box(x - viewport.left, y - viewport.top, textWidth + 16, lines.size() * 11 + 14, canvasWidth - viewport.left, canvasHeight - viewport.top);
        box[0] += viewport.left; box[1] += viewport.top;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT);
        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glDisable(GL11.GL_LIGHTING);
            drawRect(box[0], box[1], box[0] + box[2], box[1] + box[3], EDGE);
            drawRect(box[0] + 1, box[1] + 1, box[0] + box[2] - 1, box[1] + box[3] - 1, INSET);
            for (int i = 0; i < lines.size(); i++) label(lines.get(i), box[0] + 8, box[1] + 7 + i * 11, i == 0 ? ACCENT : TEXT);
        } finally { GL11.glPopAttrib(); }
    }
    @Override protected final void actionPerformed(GuiButton button) {
        if (button.enabled) { message = ""; attempt(() -> activate(button.id)); }
    }
    protected void attempt(Runnable action) {
        try { action.run(); }
        catch (IllegalArgumentException | IllegalStateException error) { message = error.getMessage() == null ? "Could not apply that change (" + error.getClass().getSimpleName() + ")." : error.getMessage(); }
    }
    @Override protected void mouseClicked(int x, int y, int button) {
        hoverControl = null;
        if (heldCanvasButton >= 0) { heldCanvasButton = -1; cancelledDrag(); }
        x = logicalX(x); y = logicalY(y);
        for (GuiTextField field : fields) field.mouseClicked(x, y, button);
        boolean control = false;
        for (Object value : buttonList) {
            GuiButton item = (GuiButton) value;
            if (item.enabled && item.visible && hit(x, y, item.xPosition, item.yPosition, item.width, item.height)) control = true;
        }
        super.mouseClicked(x, y, button);
        if (control || mc.currentScreen != this) return;
        boolean text = false;
        for (GuiTextField field : fields) if (field.isFocused()) text = true;
        if (!text && (button == 0 || button == 2)) { heldCanvasButton = button; lastDragX = x; lastDragY = y; }
        final int px = x, py = y;
        attempt(() -> clicked(px, py, button));
    }
    @Override protected void mouseClickMove(int x, int y, int button, long elapsed) {
        if (heldCanvasButton == button) dragCanvas(logicalX(x), logicalY(y), button);
    }
    private void dragCanvas(int x, int y, int button) {
        if (x == lastDragX && y == lastDragY) return;
        lastDragX = x; lastDragY = y;
        attempt(() -> dragged(x, y, button));
    }
    @Override protected void mouseReleased(int x, int y, int button) {
        finishCanvasDrag(logicalX(x), logicalY(y), button);
        super.mouseReleased(logicalX(x), logicalY(y), button);
    }
    private void finishCanvasDrag(int x, int y, int button) {
        if (heldCanvasButton != button) return;
        heldCanvasButton = -1;
        attempt(() -> released(x, y, button));
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) { escape(); return; }
        if (key == Keyboard.KEY_TAB && !fields.isEmpty()) {
            int selected = -1;
            for (int i = 0; i < fields.size(); i++) if (fields.get(i).isFocused()) selected = i;
            if (selected >= 0) fields.get(selected).setFocused(false);
            fields.get((selected + (isShiftKeyDown() ? fields.size() - 1 : 1) + fields.size()) % fields.size()).setFocused(true);
            return;
        }
        if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) { message = ""; attempt(this::submit); return; }
        for (GuiTextField field : fields) if (field.isFocused()) { field.textboxKeyTyped(character, key); return; }
        shortcut(character, key);
    }
    protected void shortcut(char character, int key) { }
    @Override public void updateScreen() { for (GuiTextField field : fields) field.updateCursorCounter(); }
    @Override public void onGuiClosed() { heldCanvasButton = -1; cancelledDrag(); Keyboard.enableRepeatEvents(false); }
    protected GuiTextField field(int x, int y, int w, String value) {
        return field(x, y, w, value, "");
    }
    protected GuiTextField field(int x, int y, int w, String value, String placeholder) {
        GuiTextField result = new StudioField(fontRendererObj, x, y, w, placeholder);
        result.setMaxStringLength(1024);
        result.setTextColor(TEXT);
        result.setText(value);
        fields.add(result);
        return result;
    }
    protected GuiButton button(int id, int x, int y, int w, String title) {
        return styledButton(id, x, y, w, title);
    }
    protected FlatButton styledButton(int id, int x, int y, int w, String title) {
        FlatButton result = new FlatButton(id, x, y, w, 20, title);
        buttonList.add(result);
        return result;
    }
    private static final class StudioField extends GuiTextField {
        private final net.minecraft.client.gui.FontRenderer font;
        private final String placeholder;

        StudioField(net.minecraft.client.gui.FontRenderer font, int x, int y, int width, String placeholder) {
            super(font, x, y, width, 18);
            this.font = font;
            this.placeholder = placeholder;
            setDisabledTextColour(StudioPalette.DISABLED);
        }

        @Override public void drawTextBox() {
            if (!getVisible()) return;
            if (!getEnableBackgroundDrawing()) {
                super.drawTextBox();
                return;
            }
            drawRect(xPosition, yPosition, xPosition + width, yPosition + height, isFocused() ? ACCENT : EDGE);
            drawRect(xPosition + 1, yPosition + 1, xPosition + width - 1, yPosition + height - 1, INSET);
            // Draw the native text, caret and selection at the same inset used by its input handlers.
            int insetY = (height - 8) / 2;
            setEnableBackgroundDrawing(false);
            xPosition += 4;
            yPosition += insetY;
            width -= 8;
            try {
                super.drawTextBox();
                if (getText().isEmpty() && !isFocused() && !placeholder.isEmpty()) {
                    font.drawString(font.trimStringToWidth(placeholder, width), xPosition, yPosition, MUTED);
                }
            } finally {
                width += 8;
                yPosition -= insetY;
                xPosition -= 4;
                setEnableBackgroundDrawing(true);
            }
        }
    }
    protected GuiButton checkBox(int id, int x, int y, int w, String title, boolean checked) {
        GuiButton result=new CheckBox(id,x,y,w,title,checked);
        buttonList.add(result);
        return result;
    }
    public static final class CheckBox extends GuiButton {
        public final boolean checked;
        public CheckBox(int id,int x,int y,int width,String title,boolean checked) {
            super(id,x,y,width,20,title); this.checked=checked;
        }
        @Override public void drawButton(Minecraft mc,int x,int y) {
            if (!visible) return;
            boolean hover=enabled && x>=xPosition && x<xPosition+width && y>=yPosition && y<yPosition+height;
            drawRect(xPosition,yPosition+3,xPosition+14,yPosition+17,hover || checked ? ACCENT : EDGE);
            drawRect(xPosition+1,yPosition+4,xPosition+13,yPosition+16,checked ? StudioPalette.PRIMARY : INSET);
            if (checked) {
                drawRect(xPosition+3,yPosition+9,xPosition+5,yPosition+11,TEXT);
                drawRect(xPosition+5,yPosition+10,xPosition+7,yPosition+12,TEXT);
                drawRect(xPosition+7,yPosition+8,xPosition+9,yPosition+10,TEXT);
                drawRect(xPosition+9,yPosition+6,xPosition+11,yPosition+8,TEXT);
            }
            mc.fontRendererObj.drawString(mc.fontRendererObj.trimStringToWidth(displayString,width-22),xPosition+22,yPosition+6,enabled ? TEXT : MUTED);
        }
    }
    protected void label(String text, int x, int y, int color) { fontRendererObj.drawString(text, x, y, color); }
    protected void panel(int x, int y, int w, int h, String title) {
        drawRect(x, y, x + w, y + h, PANEL);
        drawRect(x, y, x + w, y + 1, EDGE);
        drawRect(x, y + h - 1, x + w, y + h, EDGE);
        if (!title.isEmpty()) {
            drawRect(x, y + 1, x + w, y + 27, BAR);
            drawRect(x, y + 27, x + w, y + 28, EDGE);
            drawRect(x + 10, y + 10, x + 13, y + 18, ACCENT);
            label(fontRendererObj.trimStringToWidth(title, w - 32), x + 20, y + 10, TEXT);
        }
    }
    protected void row(int x, int y, int w, int h, int index, boolean selected, boolean hover) {
        int color = selected ? StudioPalette.SELECTED : hover ? StudioPalette.HOVER
                : index % 2 == 0 ? StudioPalette.ROW : StudioPalette.ROW_ALT;
        drawRect(x, y, x + w, y + h, color);
        if (selected) drawRect(x, y, x + 2, y + h, ACCENT);
    }
    protected void section(String title, int x, int y, int width) {
        drawRect(x, y, x + width, y + 15, BAR);
        label(fontRendererObj.trimStringToWidth(title, width - 10), x + 5, y + 4, MUTED);
    }
    protected boolean hit(int x, int y, int left, int top, int w, int h) {
        return x >= left && x < left + w && y >= top && y < top + h;
    }
    public static final class FlatButton extends GuiButton {
        private boolean highlighted;
        private boolean destructive;
        private boolean iconOnly;
        private String[] glyph;

        public FlatButton(int id, int x, int y, int w, int h, String title) { super(id, x, y, w, h, title); }
        public FlatButton highlight(boolean value) { highlighted = value; return this; }
        public FlatButton danger() { destructive = true; return this; }
        FlatButton glyph(String... pixels) { glyph = pixels; return this; }
        FlatButton icon(String... pixels) { iconOnly = true; return glyph(pixels); }

        @Override public void drawButton(Minecraft mc, int x, int y) {
            if (!visible) return;
            boolean hover = enabled && x >= xPosition && x < xPosition + width && y >= yPosition && y < yPosition + height;
            int fill = hover ? StudioPalette.HOVER : BAR;
            if (highlighted) fill = hover ? StudioPalette.PRIMARY_HOVER : StudioPalette.PRIMARY;
            if (!enabled) fill = INSET;
            int border = hover ? destructive ? DANGER : ACCENT : highlighted && enabled ? StudioPalette.PRIMARY_HOVER : EDGE;
            drawRect(xPosition + 1, yPosition, xPosition + width - 1, yPosition + height, border);
            drawRect(xPosition, yPosition + 1, xPosition + width, yPosition + height - 1, border);
            drawRect(xPosition + 1, yPosition + 1, xPosition + width - 1, yPosition + height - 1, fill);
            int color = !enabled ? StudioPalette.DISABLED : destructive ? DANGER : TEXT;
            int iconWidth = glyph == null ? 0 : glyph[0].length() + (iconOnly ? 0 : 5);
            String title = iconOnly ? "" : mc.fontRendererObj.trimStringToWidth(displayString, Math.max(0, width - 8 - iconWidth));
            int left = xPosition + (width - mc.fontRendererObj.getStringWidth(title) - iconWidth) / 2;
            if (glyph != null) {
                int top = yPosition + (height - glyph.length) / 2;
                for (int row = 0; row < glyph.length; row++) {
                    for (int column = 0; column < glyph[row].length(); column++) {
                        if (glyph[row].charAt(column) == '#') drawRect(left + column, top + row, left + column + 1, top + row + 1, color);
                    }
                }
            }
            mc.fontRendererObj.drawString(title, left + iconWidth, yPosition + (height - 8) / 2, color);
        }
    }
}
