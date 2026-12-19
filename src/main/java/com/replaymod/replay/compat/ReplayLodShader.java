package com.replaymod.replay.compat;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** BountifulStars calculates DH opacity from vanilla's far plane independently of DH's clip uniform. */
public final class ReplayLodShader {
    public static final String RADIUS = "replayModTerrainRadius";
    private static final Pattern MAIN = Pattern.compile("\\bvoid\\s+main\\s*\\(");
    private static final Pattern FADE = Pattern.compile(
            "\\bcolor\\s*\\.\\s*a\\s*\\*=\\s*smoothstep\\s*\\(\\s*far\\s*\\*\\s*0\\.4\\s*,"
            + "\\s*far\\s*\\*\\s*0\\.6\\s*,\\s*lengthCylinder\\s*\\)\\s*;");

    private ReplayLodShader() { }

    /** Patch only the DH terrain/water transition. Keep far intact for projection, fog and lighting. */
    public static String adapt(String fragment) {
        if (fragment == null || fragment.contains(RADIUS)) return fragment;
        Matcher fade = FADE.matcher(fragment);
        Matcher main = MAIN.matcher(fragment);
        if (!fade.find() || !main.find() || main.start() >= fade.start()) return fragment;
        // Programs are shared across live worlds and replays. A zero uniform is the original shader.
        return fragment.substring(0, main.start()) + "uniform float " + RADIUS + ";\n"
                + fragment.substring(main.start(), fade.start())
                + "{ float replayModFadeFar = " + RADIUS + " > 0.0 ? min(far, " + RADIUS + " / 0.6) : far;\n"
                + "color.a *= smoothstep(replayModFadeFar * 0.4, replayModFadeFar * 0.6, lengthCylinder); }"
                + fragment.substring(fade.end());
    }
}
