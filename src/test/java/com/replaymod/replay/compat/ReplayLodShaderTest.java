package com.replaymod.replay.compat;

import org.junit.Test;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.Pbuffer;
import org.lwjgl.opengl.PixelFormat;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Scanner;
import java.util.zip.ZipFile;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeNotNull;

public class ReplayLodShaderTest {
    private static final String FRAGMENT = "#version 120\nuniform float far;\nuniform float lengthCylinder;\n"
            + "void main() { vec4 color = vec4(1.0);\n"
            + "color.a *= smoothstep(far * 0.4, far * 0.6, lengthCylinder);\n"
            + "gl_FragColor = vec4(color.a); }";

    @Test public void changesOnlyTheKnownFadeAndOnlyOnce() {
        String source = FRAGMENT.replace("far * 0.4, ", "far*0.4,\n");
        String patched = ReplayLodShader.adapt(source);
        assertTrue(patched.startsWith("#version 120\n"));
        assertTrue(patched.contains("uniform float " + ReplayLodShader.RADIUS));
        assertSame(patched, ReplayLodShader.adapt(patched));
        String other = FRAGMENT.replace("lengthCylinder", "fogDistance");
        assertSame(other, ReplayLodShader.adapt(other));
    }

    @Test public void installedPackUsesTheSupportedFadeForTerrainAndWater() throws Exception {
        String pack = System.getenv("REPLAYMOD_TEST_DH_PACK");
        assumeNotNull(pack);
        try (ZipFile zip = new ZipFile(pack)) {
            for (String name : new String[]{"dh_terrain", "dh_water"}) {
                try (InputStream input = zip.getInputStream(zip.getEntry("shaders/program/" + name + ".glsl"));
                     Scanner reader = new Scanner(input, "UTF-8").useDelimiter("\\A")) {
                    String source = reader.next();
                    String patched = ReplayLodShader.adapt(source);
                    assertTrue(name, patched.contains("uniform float " + ReplayLodShader.RADIUS));
                    assertEquals(source.contains("depthtex1"), patched.contains("depthtex1"));
                    assertSame(patched, ReplayLodShader.adapt(patched));
                }
            }
        }
    }

    @Test public void gpuFillsNearPixelsOutsideCoverageAndRestoresLiveFade() throws Exception {
        assumeNotNull(System.getenv("REPLAYMOD_TEST_GL_NATIVES"));
        Pbuffer surface = new Pbuffer(8, 8, new PixelFormat(), null, null);
        try {
            surface.makeCurrent();
            GL11.glViewport(0,0,8,8);
            int program = GL20.glCreateProgram();
            int shader = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
            GL20.glShaderSource(shader, ReplayLodShader.adapt(FRAGMENT));
            GL20.glCompileShader(shader);
            assertEquals(GL20.glGetShaderInfoLog(shader,2048), GL11.GL_TRUE, GL20.glGetShaderi(shader,GL20.GL_COMPILE_STATUS));
            GL20.glAttachShader(program,shader);
            GL20.glLinkProgram(program);
            assertEquals(GL20.glGetProgramInfoLog(program,2048), GL11.GL_TRUE, GL20.glGetProgrami(program,GL20.GL_LINK_STATUS));
            GL20.glUseProgram(program);
            GL20.glUniform1f(GL20.glGetUniformLocation(program,"far"),112);
            GL20.glUniform1f(GL20.glGetUniformLocation(program,"lengthCylinder"),12);
            int radius = GL20.glGetUniformLocation(program,ReplayLodShader.RADIUS);
            assertTrue(radius >= 0);
            ByteBuffer pixel = BufferUtils.createByteBuffer(4);
            for (float r : new float[]{0,112,12,0.5f,0}) {
                GL20.glUniform1f(radius,r);
                GL11.glRectf(-1,-1,1,1);
                GL11.glReadPixels(4,4,1,1,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,pixel);
                assertEquals("radius " + r, r > 0 && r <= 12 ? 255 : 0, pixel.get(0) & 255);
            }
            GL20.glUseProgram(0);
            GL20.glDeleteProgram(program);
            GL20.glDeleteShader(shader);
        } finally {
            surface.destroy();
        }
    }
}
