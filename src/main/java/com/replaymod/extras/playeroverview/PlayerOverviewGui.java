package com.replaymod.extras.playeroverview;

import com.replaymod.replay.ReplayHandler;
import com.replaymod.replay.ReplayModReplay;
import com.replaymod.studio.StudioScreen;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.potion.Potion;
import org.lwjgl.opengl.GL11;

import java.util.Comparator;
import java.util.List;

import static net.minecraft.client.resources.I18n.format;

public class PlayerOverviewGui extends StudioScreen {
    private static final String KEY = "replaymod.gui.playeroverview.";
    private static final int WIDTH = 462, ROW = 28, PAGE = 10;
    private static final int REMEMBER = 0, SHOW = 1, HIDE = 2, BACK = 3, NEXT = 4, DONE = 5;
    private static final int FIRST_ROW = 10, FLY = 0, FOLLOW = 1, VISIBLE = 2, ACTIONS = 3;
    private final PlayerOverview extra;
    private final ReplayHandler replay;
    private final List<EntityPlayer> players;
    private int start, left, top, bottom;

    public PlayerOverviewGui(PlayerOverview extra, List<EntityPlayer> players) {
        this.extra = extra;
        this.players = players;
        replay = ReplayModReplay.instance.getReplayHandler();
        players.sort(Comparator.comparing(PlayerOverviewGui::isSpectator)
                .thenComparing(EntityPlayer::getDisplayName, String.CASE_INSENSITIVE_ORDER));
        replay.getOverlay().setVisible(false);
        canvasWidth = 720;
        canvasHeight = 422;
    }

    private int end() {
        return Math.min(players.size(), start + PAGE);
    }

    @Override protected void build() {
        buttonList.clear();
        left = (canvasWidth - WIDTH) / 2;
        top = (canvasHeight - 140 - ROW * Math.max(3, Math.min(PAGE, players.size()))) / 2;
        bottom = canvasHeight - top;
        for (int i = start; i < end(); i++) {
            int id = FIRST_ROW + (i - start) * ACTIONS;
            int y = top + 69 + (i - start) * ROW;
            EntityPlayer player = players.get(i);
            styledButton(id + FLY, left + 213, y, 72, format(KEY + "fly")).highlight(true);
            button(id + FOLLOW, left + 291, y, 98, format(KEY + "firstperson"))
                    .enabled = player instanceof EntityOtherPlayerMP;
            checkBox(id + VISIBLE, left + 414, y, 24, "", !extra.isHidden(player.getUniqueID()));
        }
        checkBox(REMEMBER, left + 12, bottom - 63, 230, format(KEY + "remembersettings"), extra.isSavingEnabled());
        button(SHOW, left + 291, bottom - 63, 76, format(KEY + "showall"));
        button(HIDE, left + 373, bottom - 63, 76, format(KEY + "hideall"));
        if (players.size() > PAGE) {
            button(BACK, left + 12, bottom - 32, 28, "<").enabled = start > 0;
            button(NEXT, left + 138, bottom - 32, 28, ">").enabled = end() < players.size();
        }
        button(DONE, left + 373, bottom - 32, 76, format("gui.done"));
    }

    @Override protected void drawContent(int x, int y, float partialTicks) {
        panel(left, top, WIDTH, bottom - top, format("replaymod.input.playeroverview"));
        label(format(KEY + "hint"), left + 12, top + 36, MUTED);
        label(format(KEY + "visible"), left + 401, top + 54, MUTED);
        if (players.isEmpty()) label(format(KEY + "empty"), left + 12, top + 75, MUTED);
        for (int i = start; i < end(); i++) {
            EntityPlayer player = players.get(i);
            int line = top + 65 + (i - start) * ROW;
            row(left + 8, line, WIDTH - 16, ROW, i, player == mc.renderViewEntity,
                    hit(x, y, left + 8, line, WIDTH - 16, ROW));
            if (player instanceof EntityOtherPlayerMP) {
                GL11.glColor4f(1, 1, 1, 1);
                mc.renderEngine.bindTexture(((EntityOtherPlayerMP) player).getLocationSkin());
                drawScaledCustomSizeModalRect(left + 14, line + 6, 8, 8, 8, 8, 16, 16, 64, 64);
                drawScaledCustomSizeModalRect(left + 14, line + 6, 40, 8, 8, 8, 16, 16, 64, 64);
            }
            label(fontRendererObj.trimStringToWidth(player.getDisplayName(), 168), left + 37, line + 10,
                    isSpectator(player) ? MUTED : TEXT);
        }
        if (players.size() > PAGE) {
            label((start + 1) + " - " + end() + " / " + players.size(), left + 48, bottom - 26, MUTED);
        }
    }

    @Override protected void scrolled(int x, int y, int amount) {
        if (hit(x, y, left, top, WIDTH, bottom - top)) {
            if (amount > 0 && start > 0) start--;
            if (amount < 0 && end() < players.size()) start++;
            build();
        }
    }

    @Override protected String buttonHelp(GuiButton button) {
        if (button.id < FIRST_ROW) {
            if (button.id == REMEMBER) return format(KEY + "remembersettings.description");
            if (button.id == BACK || button.id == NEXT) return format(KEY + "pages");
            return button.displayString;
        }
        int index = start + (button.id - FIRST_ROW) / ACTIONS;
        String name = players.get(index).getDisplayName();
        switch ((button.id - FIRST_ROW) % ACTIONS) {
            case FLY: return name + "\n" + format(KEY + "fly.help");
            case FOLLOW: return name + "\n" + format(KEY + "firstperson.help");
            default: return name + "\n" + format(KEY + "visible.help");
        }
    }

    @Override protected void activate(int id) {
        switch (id) {
            case DONE: escape(); return;
            case BACK: start = Math.max(0, start - PAGE); break;
            case NEXT: start += PAGE; break;
            case REMEMBER: extra.setSavingEnabled(!extra.isSavingEnabled()); break;
            case SHOW:
            case HIDE:
                for (EntityPlayer player : players) extra.setHidden(player.getUniqueID(), id == HIDE);
                break;
            default:
                int index = start + (id - FIRST_ROW) / ACTIONS;
                int action = (id - FIRST_ROW) % ACTIONS;
                EntityPlayer player = players.get(index);
                if (action == VISIBLE) {
                    extra.setHidden(player.getUniqueID(), !extra.isHidden(player.getUniqueID()));
                    break;
                }
                // Playback can replace the entity while this screen is open.
                EntityPlayer live = mc.theWorld.getPlayerEntityByUUID(player.getUniqueID());
                if (live == null || (action == FOLLOW && !(live instanceof EntityOtherPlayerMP))) {
                    message = format(KEY + "missing");
                    return;
                }
                mc.gameSettings.thirdPersonView = 0;
                if (action == FLY) replay.flyToPlayer(live);
                else replay.spectateEntity(live);
                escape();
                return;
        }
        build();
    }

    @Override public void onGuiClosed() {
        super.onGuiClosed();
        if (ReplayModReplay.instance.getReplayHandler() == replay) {
            replay.getOverlay().setVisible(true);
            extra.saveHiddenPlayers();
        }
    }

    private static boolean isSpectator(EntityPlayer player) {
        return player.isInvisible() && player.getActivePotionEffect(Potion.invisibility) == null;
    }
}
