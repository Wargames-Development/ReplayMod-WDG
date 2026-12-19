package com.replaymod.recording.gui;

import com.replaymod.core.utils.Utils;
import com.replaymod.core.versions.MCVer;
import com.replaymod.editor.gui.MarkerProcessor;
import com.replaymod.recording.packet.PacketListener;
import de.johni0702.minecraft.gui.container.GuiPanel;
import de.johni0702.minecraft.gui.container.VanillaGuiScreen;
import de.johni0702.minecraft.gui.element.GuiButton;
import de.johni0702.minecraft.gui.layout.CustomLayout;
import de.johni0702.minecraft.gui.layout.HorizontalLayout;
import de.johni0702.minecraft.gui.utils.EventRegistrations;
import de.johni0702.minecraft.gui.versions.callbacks.InitScreenCallback;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiScreen;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

public class GuiRecordingControls extends EventRegistrations {
    private Supplier<PacketListener> start;
    private Runnable stop;
    private PacketListener packetListener;
    private boolean paused;
    private boolean stopped;
    private int lastControlTime;

    // Keep Pause and Resume ordered even when no packets arrive between clicks.
    private void mark(String name) {
        lastControlTime = Math.max(lastControlTime, (int) packetListener.getCurrentDuration()) + 1;
        packetListener.addMarker(name, lastControlTime);
    }

    private GuiPanel panel = new GuiPanel().setLayout(new HorizontalLayout().setSpacing(4));

    private GuiButton buttonPauseResume = new GuiButton(panel).onClick(() -> {
        if (Utils.ifMinimalModeDoPopup(panel, () -> {})) return;
        if (paused) {
            mark(MarkerProcessor.MARKER_NAME_END_CUT);
        } else {
            mark(MarkerProcessor.MARKER_NAME_START_CUT);
        }
        paused = !paused;
        updateState();
    }).setSize(98, 20);

    private GuiButton buttonStartStop = new GuiButton(panel).onClick(() -> {
        if (Utils.ifMinimalModeDoPopup(panel, () -> {})) return;
        if (stopped) {
            packetListener = start.get();
            if (packetListener == null) return;
            lastControlTime = 0;
            paused = stopped = false;
        } else {
            stop.run();
            packetListener = null;
            paused = stopped = true;
        }
        updateState();
    }).setSize(98, 20);

    public GuiRecordingControls(PacketListener packetListener,
                                Supplier<PacketListener> start, Runnable stop) {
        this.packetListener = packetListener;

        this.start = start;
        this.stop = stop;
        paused = stopped = packetListener == null;

        updateState();
    }

    private void updateState() {
        buttonPauseResume.setI18nLabel("replaymod.gui.recording." + (paused ? "resume" : "pause"));
        buttonStartStop.setI18nLabel("replaymod.gui.recording." + (stopped ? "start" : "stop"));

        buttonPauseResume.setEnabled(!stopped);
    }

    { on(InitScreenCallback.EVENT, this::injectIntoIngameMenu); }
    private void injectIntoIngameMenu(GuiScreen guiScreen, List<net.minecraft.client.gui.GuiButton> buttonList) {
        if (!(guiScreen instanceof GuiIngameMenu)) {
            return;
        }
        Function<Integer, Integer> yPos =
                MCVer.findButton(buttonList, "menu.returnToMenu", 1)
                        .map(Optional::of)
                        .orElse(MCVer.findButton(buttonList, "menu.disconnect", 1))
                        .<Function<Integer, Integer>>map(it -> (height) -> it.yPosition)
                        .orElse((height) -> height / 4 + 120 - 16);
        VanillaGuiScreen vanillaGui = VanillaGuiScreen.wrap(guiScreen);
        vanillaGui.setLayout(new CustomLayout<de.johni0702.minecraft.gui.container.GuiScreen>(vanillaGui.getLayout()) {
            @Override
            protected void layout(de.johni0702.minecraft.gui.container.GuiScreen container, int width, int height) {
                pos(panel, width / 2 - 100, yPos.apply(height) + 16 + 8);
            }
        }).addElements(null, panel);
    }
}
