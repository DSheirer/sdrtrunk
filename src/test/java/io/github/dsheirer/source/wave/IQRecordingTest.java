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
package io.github.dsheirer.source.wave;

import java.io.File;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class IQRecordingTest
{
    private static IQRecording parse(String name)
    {
        return IQRecording.parse(new File(name));
    }

    @Test
    void parsesHertzFrequency()
    {
        IQRecording r = parse("20261102-071525_toronto_AIRSPY_424461724Hz_10MSps.iq");
        assertNotNull(r);
        assertEquals(LocalDateTime.of(2026, 11, 2, 7, 15, 25), r.getStartTime());
        assertEquals("toronto", r.getLabel());
        assertEquals("AIRSPY", r.getTunerType());
        assertEquals(424461724L, r.getCenterFrequency());
        assertEquals(10_000_000d, r.getSampleRate());
    }

    @Test
    void parsesKilohertzAndMegahertzFrequency()
    {
        assertEquals(855_125_000L, parse("20261102-072949_toronto_AIRSPY_855125kHz_10MSps.iq").getCenterFrequency());
        assertEquals(412_000_000L, parse("20261102-071621_toronto_AIRSPY_412MHz_10MSps.iq").getCenterFrequency());
        assertEquals(860_880_000L, parse("20261102-071621_toronto_AIRSPY_860.88MHz_10MSps.iq").getCenterFrequency());
    }

    @Test
    void parsesOptionalAndUnderscoredLabels()
    {
        IQRecording noLabel = parse("20261102-071525_AIRSPY_424461724Hz_10MSps.iq");
        assertNotNull(noLabel);
        assertNull(noLabel.getLabel());
        assertEquals("AIRSPY", noLabel.getTunerType());

        IQRecording underscored = parse("20261102-071525_toronto_north_AIRSPY_424461724Hz_2.5MSps.iq");
        assertNotNull(underscored);
        assertEquals("toronto_north", underscored.getLabel());
        assertEquals("AIRSPY", underscored.getTunerType());
        assertEquals(2_500_000d, underscored.getSampleRate());
    }

    @Test
    void rejectsUnparseableNames()
    {
        assertNull(parse("recording.iq"));
        assertNull(parse("20261102-071525_toronto_AIRSPY_424461724Hz_10MSps.wav"));
        assertNull(parse("20261302-071525_toronto_AIRSPY_424461724Hz_10MSps.iq")); //Invalid month
    }

    @Test
    void formatsSampleRate()
    {
        assertEquals("10MSps", IQRecording.formatSampleRate(10_000_000));
        assertEquals("2.5MSps", IQRecording.formatSampleRate(2_500_000));
        assertEquals("2.048MSps", IQRecording.formatSampleRate(2_048_000));
        assertEquals("25kSps", IQRecording.formatSampleRate(25_000));
        assertEquals("12.5kSps", IQRecording.formatSampleRate(12_500));
        assertEquals("26.042kSps", IQRecording.formatSampleRate(26_041.666));
        assertEquals("800Sps", IQRecording.formatSampleRate(800));
    }

    @Test
    void createdFileNamesRoundTrip()
    {
        LocalDateTime start = LocalDateTime.of(2026, 11, 3, 14, 5, 9);

        String name = IQRecording.createFileName(start, null, "AIRSPY", 851_012_500L, 10_000_000);
        assertEquals("20261103-140509_AIRSPY_851012500Hz_10MSps.iq", name);

        String channel = IQRecording.createFileName(start, "Site 1_Control", "SDRTRUNK", 851_012_500L, 25_000);
        assertEquals("20261103-140509_Site 1_Control_SDRTRUNK_851012500Hz_25kSps.iq", channel);
        IQRecording parsed = parse(channel);
        assertNotNull(parsed);
        assertEquals(start, parsed.getStartTime());
        assertEquals("Site 1_Control", parsed.getLabel());
        assertEquals("SDRTRUNK", parsed.getTunerType());
        assertEquals(851_012_500L, parsed.getCenterFrequency());
        assertEquals(25_000d, parsed.getSampleRate());

        //Underscores in the tuner type would break parsing - they're replaced with hyphens
        IQRecording hf = parse(IQRecording.createFileName(start, null, "AIRSPY_HF", 7_200_000L, 768_000));
        assertNotNull(hf);
        assertEquals("AIRSPY-HF", hf.getTunerType());
        assertEquals(768_000d, hf.getSampleRate());
    }

    @Test
    void detectsExtension()
    {
        assertTrue(IQRecording.hasIQExtension(new File("a.IQ")));
        assertFalse(IQRecording.hasIQExtension(new File("a.wav")));
        assertFalse(IQRecording.hasIQExtension(null));
        assertTrue(IQRecording.hasIQExtension(new File("a.cs16")));
        assertTrue(IQRecording.hasIQExtension(new File("a.CS16")));
        assertTrue(IQRecording.hasIQExtension(new File("a.cs8")));
        assertTrue(IQRecording.hasIQExtension(new File("a.CU8")));
        assertTrue(IQRecording.hasIQExtension(new File("a.cf32")));
        assertFalse(IQRecording.hasIQExtension(new File("a.cs32")));
        assertFalse(IQRecording.hasIQExtension(new File("cf32")));
    }

    @Test
    void identifiesSampleFormat()
    {
        assertEquals(IQSampleFormat.INT16, IQRecording.getSampleFormat(new File("a.iq")));
        assertEquals(IQSampleFormat.INT16, IQRecording.getSampleFormat(new File("a.cs16")));
        assertEquals(IQSampleFormat.UINT8, IQRecording.getSampleFormat(new File("a.cu8")));
        assertEquals(IQSampleFormat.INT8, IQRecording.getSampleFormat(new File("a.CS8")));
        assertEquals(IQSampleFormat.FLOAT32, IQRecording.getSampleFormat(new File("a.cf32")));
        assertNull(IQRecording.getSampleFormat(new File("a.wav")));
        assertNull(IQRecording.getSampleFormat(null));
    }

    @Test
    void parsesEightBitAndFloatRecordings()
    {
        for(String extension : new String[]{"cu8", "cs8", "cf32"})
        {
            IQRecording r = parse("20261102-071525_toronto_RTL-SDR_851012500Hz_2.4MSps." + extension);
            assertNotNull(r, extension);
            assertEquals("RTL-SDR", r.getTunerType());
            assertEquals(851_012_500L, r.getCenterFrequency());
            assertEquals(2_400_000d, r.getSampleRate());
        }

        assertEquals(IQSampleFormat.FLOAT32,
            parse("20261102-071525_AIRSPY_424461724Hz_10MSps.cf32").getSampleFormat());
    }

    @Test
    void parsesCs16Recording()
    {
        IQRecording r = parse("20261102-071525_toronto_AIRSPY_424461724Hz_10MSps.cs16");
        assertNotNull(r);
        assertEquals("toronto", r.getLabel());
        assertEquals("AIRSPY", r.getTunerType());
        assertEquals(424_461_724L, r.getCenterFrequency());
        assertEquals(10_000_000d, r.getSampleRate());
        assertNull(parse("20261102-071525_toronto_AIRSPY_424461724Hz_10MSps.cs32"));
    }

    @Test
    void createdCs16FileNamesRoundTrip()
    {
        LocalDateTime start = LocalDateTime.of(2026, 11, 3, 14, 5, 9);
        String name = IQRecording.createFileName(start, "Site 1", "SDRTRUNK", 851_012_500L, 25_000, ".cs16");
        assertEquals("20261103-140509_Site 1_SDRTRUNK_851012500Hz_25kSps.cs16", name);
        assertEquals(name, IQRecording.createFileName(start, "Site 1", "SDRTRUNK", 851_012_500L, 25_000,
            "cs16"));
        IQRecording parsed = parse(name);
        assertNotNull(parsed);
        assertEquals(851_012_500L, parsed.getCenterFrequency());
        assertEquals(25_000d, parsed.getSampleRate());
    }
}
