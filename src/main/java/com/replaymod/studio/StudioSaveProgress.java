package com.replaymod.studio;

import de.johni0702.minecraft.gui.GuiRenderer;
import de.johni0702.minecraft.gui.RenderInfo;
import de.johni0702.minecraft.gui.element.advanced.GuiProgressBar;
import de.johni0702.minecraft.gui.utils.lwjgl.ReadableDimension;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.resources.I18n;

import static com.replaymod.studio.StudioPalette.*;

public final class StudioSaveProgress extends GuiProgressBar {
    // The writer thread reports progress only once marker processing begins.
    private volatile float fraction = Float.NaN;

    public StudioSaveProgress() {
        setSize(190, 36);
    }

    @Override public GuiProgressBar setProgress(float progress) {
        fraction = Math.max(0, Math.min(1, progress));
        return this;
    }

    @Override public float getProgress() {
        return fraction;
    }

    @Override public void draw(GuiRenderer renderer, ReadableDimension size, RenderInfo info) {
        int width = size.getWidth(), track = width - 22;
        float progress = fraction;
        FontRenderer font = Minecraft.getMinecraft().fontRendererObj;
        String title = I18n.format("replaymod.gui.replaysaving.title");
        renderer.drawRect(0, 0, width, 36, EDGE);
        renderer.drawRect(1, 1, width - 2, 34, SURFACE);
        renderer.drawRect(10, 8, 3, 9, ACCENT);
        renderer.drawString(19, 9, TEXT, font.trimStringToWidth(title, width - 62), false);
        renderer.drawRect(11, 24, track, 4, VIEWER);
        if (Float.isNaN(progress)) {
            double phase = Minecraft.getSystemTime() % 1800 * Math.PI / 900;
            int length = track / 4;
            int offset = (int) ((track - length) * (1 - Math.cos(phase)) / 2);
            renderer.drawRect(11 + offset, 24, length, 4, ACCENT);
        } else {
            String percent = (int) (100 * progress) + "%";
            renderer.drawString(width - 11 - font.getStringWidth(percent), 9, ACCENT, percent, false);
            renderer.drawRect(11, 24, Math.round(track * progress), 4, ACCENT);
        }
    }
}
