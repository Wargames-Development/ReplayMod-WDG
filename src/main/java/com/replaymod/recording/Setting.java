package com.replaymod.recording;

import com.replaymod.core.SettingsRegistry;

public final class Setting<T> extends SettingsRegistry.SettingKeys<T> {
    public static final Setting<Boolean> RECORD_SINGLEPLAYER = make("recordSingleplayer", "recordsingleplayer", true);
    // Legacy configs persisted recordServer=true even when the user never opted in.
    public static final Setting<Boolean> RECORD_SERVER = make("recordServerOnJoin", "recordserver", false);
    public static final Setting<Boolean> AUTO_START_RECORDING = make("autoStartRecording", "autostartrecording", true);
    public static final Setting<Boolean> AUTO_POST_PROCESS = make("autoPostProcess", null, true);
    public static final Setting<Boolean> RENAME_DIALOG = make("renameDialog", "rename_recording_dialog", true);

    private static <T> Setting<T> make(String key, String displayName, T defaultValue) {
        return new Setting<>(key, displayName, defaultValue);
    }

    public Setting(String key, String displayString, T defaultValue) {
        super("recording", key, displayString == null ? null : "replaymod.gui.settings." + displayString, defaultValue);
    }

    public static boolean shouldAutoStart(boolean enabled, boolean automatic, Boolean serverOverride) {
        return enabled && (serverOverride == null ? automatic : serverOverride);
    }
}
