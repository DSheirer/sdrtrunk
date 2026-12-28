/*
 * *****************************************************************************
 * Copyright (C) 2014-2026 Dennis Sheirer
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>
 * ****************************************************************************
 */

package io.github.dsheirer.audio.codec.mbe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.module.decode.dstar.audio.DSTARAudioModule;
import io.github.dsheirer.settings.Setting;
import io.github.dsheirer.settings.Settings;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.tools.ToolProvider;
import jmbe.iface.IAudioCodec;
import jmbe.iface.IAudioCodecV2;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests that running audio modules switch to a different JMBE library when the user changes it, using stub libraries
 * that are compiled by the test.
 */
public class JmbeAudioModuleReloadTest
{
    private static final String SOURCE = """
        package jmbe;
        import java.util.*;
        import jmbe.frame.ICorrectedFrame;
        import jmbe.iface.*;
        public class JMBEAudioLibraryV3 implements IAudioCodecLibraryV3
        {
            public String getVersion() { return "Stub 3.$MINOR.0"; }
            public int getMajorVersion() { return 3; }
            public int getMinorVersion() { return $MINOR; }
            public int getBuildVersion() { return 0; }
            public boolean supports(String codec) { return $MINOR >= 2; }
            public IAudioCodec getAudioConverter(String codec) { return getAudioConverterV3(codec); }
            public IAudioCodecV2 getAudioConverterV2(String codec) { return getAudioConverterV3(codec); }
            public IAudioCodecV3 getAudioConverterV3(String codec)
            {
                if(!supports(codec)) { throw new IllegalArgumentException(codec); }
                return new Codec();
            }
            public static class Codec implements IAudioCodecV3
            {
                private final Map<String,Object> mFeatures = new TreeMap<>();
                public String getCodecName() { return "3.$MINOR"; }
                public float[] getAudio(byte[] frame) { return new float[160]; }
                public float[] getAudio(ICorrectedFrame frame) { return new float[160]; }
                public IAudioWithMetadata getAudioWithMetadata(byte[] frame) { return null; }
                public IAudioWithMetadata getAudioWithMetadata(ICorrectedFrame frame) { return null; }
                public void reset() {}
                public List<String> getFeatures() { return List.of(FEATURE_AUTOMATIC_GAIN_CONTROL); }
                public void setFeature(String feature, Object value)
                {
                    if(!supportsFeature(feature)) { throw new IllegalArgumentException(feature); }
                    mFeatures.put(feature, value);
                }
                public String toString() { return mFeatures.toString(); }
            }
        }
        """;

    @TempDir
    Path mDirectory;
    private Settings mSettings;
    private DSTARAudioModule mModule;

    @BeforeEach
    public void setUp() throws Exception
    {
        clear();
        mSettings = new Settings();
    }

    @AfterEach
    public void tearDown() throws Exception
    {
        if(mModule != null)
        {
            mModule.dispose();
        }

        clear();
    }

    /**
     * Clears the shared library, so that the stub library isn't used by other tests.
     */
    private static void clear() throws Exception
    {
        Setting.JMBE_LIBRARY_PATH.with().remove();

        for(String name: new String[]{"sLoadedJmbeAudioConverterClass", "sLoadedLibraryPath"})
        {
            Field field = JmbeAudioModule.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(null, null);
        }
    }

    /**
     * Compiles a stub library, as a folder of classes.  Version 3.2 and later support the D-STAR codec.
     */
    private Path library(int minor) throws Exception
    {
        Path library = Files.createDirectories(mDirectory.resolve("jmbe-3." + minor + ".0"));
        Path source = library.resolve("JMBEAudioLibraryV3.java");
        Files.writeString(source, SOURCE.replace("$MINOR", String.valueOf(minor)));
        String classPath = Path.of(IAudioCodec.class.getProtectionDomain().getCodeSource().getLocation().toURI())
            .toString();
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "-proc:none", "-cp", classPath,
            "-d", library.toString(), source.toString()));
        return library;
    }

    private void install(Path library)
    {
        mSettings.getJmbeLibrarySettings().setPathJmbeLibrary(library);
    }

    private DSTARAudioModule module()
    {
        mModule = new DSTARAudioModule(mSettings, new AliasList("test"));
        mModule.setFeature(IAudioCodecV2.FEATURE_AUTOMATIC_GAIN_CONTROL, false);
        mModule.setFeature(IAudioCodecV2.FEATURE_TONE_GENERATOR_GAIN, 0.5f); //Stub doesn't support this one
        return mModule;
    }

    @Test
    public void updateAddsCodecThatOldLibraryLacks() throws Exception
    {
        install(library(1));
        DSTARAudioModule module = module();
        assertNull(module.getAudioCodec());

        install(library(2));
        assertEquals("3.2", module.getAudioCodec().getCodecName());
        assertEquals("{" + IAudioCodecV2.FEATURE_AUTOMATIC_GAIN_CONTROL + "=false}",
            module.getAudioCodec().toString(), "the channel's audio settings are applied");
    }

    @Test
    public void updateReplacesCodecAndKeepsSettings() throws Exception
    {
        install(library(2));
        DSTARAudioModule module = module();
        install(library(3));
        assertEquals("3.3", module.getAudioCodec().getCodecName());
        assertEquals("{" + IAudioCodecV2.FEATURE_AUTOMATIC_GAIN_CONTROL + "=false}",
            module.getAudioCodec().toString());
    }

    @Test
    public void codecIsKeptWithoutReplacement() throws Exception
    {
        install(library(2));
        DSTARAudioModule module = module();

        install(Files.createDirectories(mDirectory.resolve("empty")));
        assertNotNull(module.getAudioCodec(), "library that can't be loaded");
        assertEquals("3.2", module.getAudioCodec().getCodecName());

        IAudioCodec codec = module.getAudioCodec();
        install(library(1));
        assertSame(codec, module.getAudioCodec(), "library without the codec");

        mSettings.getJmbeLibrarySettings().resetPathJmbeLibrary();
        assertSame(codec, module.getAudioCodec(), "library path removed");
    }
}
