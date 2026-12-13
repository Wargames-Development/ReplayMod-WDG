package com.replaymod.replay.gui.screen;

import com.replaymod.studio.StudioPalette;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.network.NetworkManager;

public class GuiOpeningReplay extends GuiScreen {
    private final NetworkManager networkManager;

    public GuiOpeningReplay(NetworkManager networkManager) {
        this.networkManager = networkManager;
    }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawRect(0, 0, width, height, StudioPalette.BACKGROUND);
        int half = Math.min(140, width / 2 - 8), top = height / 2 - 31;
        int left = width / 2 - half, right = width / 2 + half;
        drawRect(left, top, right, top + 62, StudioPalette.SURFACE);
        drawRect(left, top, right, top + 25, StudioPalette.BAR);
        drawRect(left + 9, top + 8, left + 11, top + 17, StudioPalette.ACCENT);
        fontRendererObj.drawString("Loading recording…", left + 17, top + 8, StudioPalette.TEXT);
        fontRendererObj.drawString(fontRendererObj.trimStringToWidth("Press T to open the cinematic editor.", half * 2 - 34),
                left + 17, top + 38, StudioPalette.MUTED);
    }

    @Override
    public void handleInput() {
        networkManager.processReceivedPackets();
    }
}
