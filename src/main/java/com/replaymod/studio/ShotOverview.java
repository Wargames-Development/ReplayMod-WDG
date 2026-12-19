package com.replaymod.studio;

import com.replaymod.simplepathing.SPTimeline;
import net.minecraft.client.gui.FontRenderer;

import java.util.SortedSet;

import static com.replaymod.studio.StudioPalette.*;
import static net.minecraft.client.gui.Gui.drawRect;

/** Read-only video clock for shot setup. Both rows share the editor's output time. */
final class ShotOverview {
    private static final int LEFT = 482;
    private final SortedSet<Long> keys;
    private final long cursor;
    private final ShotRecipe.Edit edit;
    private int top, width;
    private long from, to, limit;

    ShotOverview(SPTimeline timeline, long cursor, ShotRecipe.Edit edit) {
        keys = ShotGroups.visibleTimes(timeline, false);
        this.cursor = cursor;
        this.edit = edit;
    }

    void layout(int canvasWidth, int canvasHeight, String start, String duration) {
        top = canvasHeight - 153;
        width = canvasWidth - 36 - LEFT;
        // Read timing independently of path generation so even rejected placements are visible.
        try {
            from = StudioTime.parse(start);
            to = from + StudioTime.parse(duration);
            if (to <= from || to > Integer.MAX_VALUE) to = -1;
        } catch (IllegalArgumentException incomplete) {
            to = -1;
        }
        long end = Math.max(cursor, Math.max(to, keys.isEmpty() ? 0 : keys.last()));
        limit = Math.min(Integer.MAX_VALUE, Math.max(1000, end + end / 20));
    }

    int pixel(long time) {
        return TimelineGraphics.pixel(time, 0, limit, LEFT, width);
    }

    long existingTime(int x) {
        long time = TimelineGraphics.time(x, 0, limit, LEFT, width);
        long nearest = time, distance = Long.MAX_VALUE;
        for (long key : keys) {
            if (Math.abs(pixel(key) - x) <= 4 && Math.abs(key - time) < distance) {
                nearest = key;
                distance = Math.abs(key - time);
            }
        }
        return nearest;
    }

    int pick(AutomatedShot.Plan plan, int x, int y) {
        if (to < 0 || Math.abs(y - (top + 60)) > 8) return -1;
        int best = -1, distance = 7;
        for (int i = 0; i < plan.handles.size(); i++) {
            int delta = Math.abs(x - pixel(plan.handles.get(i).time));
            if (delta < distance) { best = i; distance = delta; }
        }
        return best;
    }

    private long tickStep() {
        long minimum = limit / Math.max(1, width / 84);
        for (long unit = 100; ; unit *= 10) {
            if (unit >= minimum) return unit;
            if (2 * unit >= minimum) return 2 * unit;
            if (5 * unit >= minimum) return 5 * unit;
        }
    }

    void draw(FontRenderer font, int mx, int my, AutomatedShot.Plan plan, int selected, boolean error) {
        int right = LEFT + width;
        int color = error ? WARNING : ACTION;
        boolean hover = mx >= LEFT && mx <= right && my >= top + 17 && my < top + 69;
        drawRect(408, top, right + 8, top + 69, INSET);
        drawRect(408, top, right + 8, top + 17, BAR);
        font.drawString("Video timeline", 414, top + 5, TEXT);
        String range = to < 0 ? "Check video start and duration" : StudioTime.format(from) + " - " + StudioTime.format(to);
        font.drawString("Draft   " + range, 518, top + 5, color);
        String clock = "Playhead   " + StudioTime.format(cursor);
        font.drawString(clock, right - font.getStringWidth(clock), top + 5, PLAYHEAD);
        font.drawString("Existing", 414, top + 39, ACCENT);
        font.drawString("Draft", 414, top + 56, color);
        drawRect(LEFT, top + 35, right, top + 51, ROW);
        drawRect(LEFT, top + 52, right, top + 68, ROW_ALT);
        long step = tickStep();
        for (long t = 0; t <= limit; t += step) {
            int x = pixel(t);
            String stamp = StudioTime.format(t);
            if (x + font.getStringWidth(stamp) <= right) font.drawString(stamp, x, top + 21, MUTED);
            drawRect(x, top + 31, x + 1, top + 68, EDGE);
        }
        if (keys.isEmpty()) font.drawString("No shots placed", LEFT + 6, top + 39, MUTED);
        else {
            drawRect(pixel(keys.first()), top + 38, pixel(keys.last()), top + 49, SELECTED);
            if (edit != null) drawRect(pixel(edit.start), top + 38, pixel(edit.end), top + 49, PRIMARY_HOVER);
            for (long key : keys) TimelineGraphics.diamond(pixel(key), top + 43, 4, ACCENT);
        }
        if (to >= 0) {
            int a = pixel(from), b = pixel(to);
            drawRect(a, top + 54, b + 1, top + 67, error ? PRIMARY : ACTION_FILL);
            drawRect(a, top + 54, b + 1, top + 56, color);
            for (int x : new int[]{a, b}) drawRect(x, top + 34, x + 1, top + 67, color);
        }
        int head = pixel(cursor);
        drawRect(head, top + 32, head + 1, top + 68, PLAYHEAD);
        drawRect(head - 3, top + 30, head + 4, top + 34, PLAYHEAD);
        if (plan != null && !plan.handles.isEmpty()) {
            for (AutomatedShot.Frame handle : plan.handles)
                TimelineGraphics.diamond(pixel(handle.time), top + 60, 3, ACTION);
            TimelineGraphics.diamond(pixel(plan.handles.get(selected).time), top + 60, 5, TEXT);
        }
        if (hover) {
            long time = TimelineGraphics.time(mx, 0, limit, LEFT, width);
            int point = plan == null ? -1 : pick(plan, mx, my);
            if (point >= 0) time = plan.handles.get(point).time;
            if (my >= top + 35 && my < top + 51) time = existingTime(mx);
            drawRect(pixel(time), top + 33, pixel(time) + 1, top + 68, TEXT);
            font.drawString((point < 0 ? "Time   " : "Point " + (point + 1) + "   ") + StudioTime.format(time), 750, top + 5, TEXT);
        }
    }
}
