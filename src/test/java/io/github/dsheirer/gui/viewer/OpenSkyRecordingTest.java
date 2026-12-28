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
package io.github.dsheirer.gui.viewer;

import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.opensky.OpenSkyMessage;
import io.github.dsheirer.module.decode.opensky.message.OpenSkyBroadcast;
import java.io.File;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Decodes the DART OpenSky channel recordings, when they are available, with the message viewer's recording processor.
 * Each recording is about 107 seconds, or about 3680 slots.
 */
class OpenSkyRecordingTest
{
    private static final String DIRECTORY = "D:/recordings/OpenSky/";

    @Test
    void strongChannels() throws Exception
    {
        for(String name : List.of("20250326_195615_856062500_extract_2_baseband.wav",
            "20250326_195615_856237500_extract_baseband.wav", "20250326_195615_857687500_extract_baseband.wav"))
        {
            for(boolean useDecoderMessages : new boolean[]{false, true})
            {
                int[] counts = decode(name, useDecoderMessages);
                //Nearly every slot starts at its own sync; 857.6875 MHz is weaker than the other two
                boolean weaker = name.contains("857687500");
                assertTrue(counts[0] >= (weaker ? 3550 : 3600), name + " synced slots " + counts[0]);
                assertTrue(counts[1] <= (weaker ? 120 : 50), name + " slots without a sync " + counts[1]);
            }
        }
    }

    @Test
    void weakChannels() throws Exception
    {
        for(String name : List.of("20250326_195615_857237500_extract_baseband.wav",
            "20250326_195615_858037500_extract_baseband.wav", "20250326_195615_858237500_extract_baseband.wav"))
        {
            for(boolean useDecoderMessages : new boolean[]{false, true})
            {
                int[] counts = decode(name, useDecoderMessages);
                assertTrue(counts[0] >= 1000, name + " synced slots " + counts[0]);
            }
        }
    }

    /**
     * Recordings of the same channels from about five minutes earlier.
     */
    @Test
    void earlierRecordings() throws Exception
    {
        Map<String,Integer> minimumSyncedSlots = Map.of("20250326_195146_856062500_extract_baseband.wav", 3600,
            "20250326_195146_856237500_extract_baseband.wav", 3600, "20250326_195146_857237500_extract_baseband.wav", 2900,
            "20250326_195146_857687500_extract_baseband.wav", 3600, "20250326_195146_858037500_extract_baseband.wav", 3600,
            "20250326_195146_858237500_extract_baseband.wav", 2500);

        for(Map.Entry<String,Integer> entry : minimumSyncedSlots.entrySet())
        {
            int[] counts = decode(entry.getKey(), true);
            assertTrue(counts[0] >= entry.getValue(), entry.getKey() + " synced slots " + counts[0]);
        }
    }

    /**
     * Recordings of the same channels from about two and a half minutes earlier.
     */
    @Test
    void middleRecordings() throws Exception
    {
        Map<String,Integer> minimumSyncedSlots = Map.of("20250326_195333_856062500_extract_baseband.wav", 3600,
            "20250326_195333_856237500_extract_baseband.wav", 3600, "20250326_195333_857237500_extract_baseband.wav", 2300,
            "20250326_195333_857687500_extract_baseband.wav", 3350, "20250326_195333_858037500_extract_baseband.wav", 3450,
            "20250326_195333_858237500_extract_baseband.wav", 2100);

        for(Map.Entry<String,Integer> entry : minimumSyncedSlots.entrySet())
        {
            int[] counts = decode(entry.getKey(), true);
            assertTrue(counts[0] >= entry.getValue(), entry.getKey() + " synced slots " + counts[0]);
        }
    }

    /**
     * Later recordings of the same channels.  Two are 30 seconds, or about 1020 slots.
     */
    @Test
    void laterRecordings() throws Exception
    {
        Map<String,Integer> minimumSyncedSlots = Map.of("20250326_195802_856062500_extract_baseband.wav", 3600,
            "20250326_195802_856237500_extract_baseband.wav", 1000, "20250326_195802_857237500_extract_baseband.wav", 1500,
            "20250326_195802_857687500_extract_baseband.wav", 3600, "20250326_195802_858037500_extract_baseband.wav", 3250,
            "20250326_195802_858237500_extract_baseband.wav", 350);

        for(Map.Entry<String,Integer> entry : minimumSyncedSlots.entrySet())
        {
            int[] counts = decode(entry.getKey(), true);
            assertTrue(counts[0] >= entry.getValue(), entry.getKey() + " synced slots " + counts[0]);
        }
    }

    /**
     * Slot headers decode, and the superframe slot counter steps 1 to 15 from slot to slot.  The counter skips a value
     * about once every 20 slots, so its cycle averages about 14.5 slots.
     */
    @Test
    void headers() throws Exception
    {
        for(String name : List.of("20250326_195146_856062500_extract_baseband.wav",
            "20250326_195146_856237500_extract_baseband.wav"))
        {
            File file = new File(DIRECTORY + name);
            Assumptions.assumeTrue(file.exists(), "OpenSky recording not available");
            int slots = 0, valid = 0, steps = 0, counted = 0;
            OpenSkyMessage previous = null;

            for(MessagePackage messagePackage : new OpenSkyViewer.Processor(file).load(true))
            {
                if(messagePackage.getMessage() instanceof OpenSkyMessage slot && !slot.isPredicted())
                {
                    slots++;

                    if(slot.getHeader().isValid())
                    {
                        valid++;

                        if(previous != null && Math.abs(slot.getTimestamp() - previous.getTimestamp() - 29) <= 2)
                        {
                            counted++;

                            if(slot.getHeader().getSuperframeSlot() ==
                                previous.getHeader().getSuperframeSlot() % 15 + 1)
                            {
                                steps++;
                            }
                        }

                        previous = slot;
                    }
                    else
                    {
                        previous = null;
                    }
                }
            }

            System.out.println(name + " slots " + slots + " valid headers " + valid + " counter steps " + steps +
                " of " + counted);
            assertTrue(valid >= slots * 0.95, name + " valid headers " + valid + " of " + slots);
            assertTrue(steps >= counted * 0.9, name + " counter steps " + steps + " of " + counted);
        }
    }

    /**
     * Slot headers decode on the stronger channels of every visit: March 2020, which may have dropped samples, March 2024
     * in Greenville, March 2025, and October 2025, where about half the slots carry a different header pattern.
     */
    @Test
    void headerDecoding() throws Exception
    {
        Map<String,Double> minimumValid = new java.util.TreeMap<>();
        minimumValid.put("20200305_223452_857237500", 0.95);
        minimumValid.put("20200305_223452_857687500", 0.93);
        minimumValid.put("20240321_215458_857237500", 0.70);
        minimumValid.put("20250326_195146_856062500", 0.98);
        minimumValid.put("20250326_195146_856237500", 0.97);
        minimumValid.put("20250326_195146_857687500", 0.93);
        minimumValid.put("20251015_200652_856062500", 0.98);
        minimumValid.put("20251015_200652_856237500", 0.98);
        minimumValid.put("20251015_200652_857237500", 0.94);
        minimumValid.put("20251015_200652_857687500", 0.94);
        minimumValid.put("20251015_200652_858037500", 0.60);
        minimumValid.put("20251015_200840_856062500", 0.98);
        minimumValid.put("20251015_200840_856237500", 0.98);
        minimumValid.put("20251015_200840_857237500", 0.91);
        minimumValid.put("20251015_200840_857687500", 0.92);

        for(Map.Entry<String,Double> entry : minimumValid.entrySet())
        {
            File file = new File(DIRECTORY + entry.getKey() + "_extract_baseband.wav");
            Assumptions.assumeTrue(file.exists(), "OpenSky recording not available");
            int slots = 0, valid = 0;

            for(MessagePackage messagePackage : new OpenSkyViewer.Processor(file).load(true))
            {
                if(messagePackage.getMessage() instanceof OpenSkyMessage slot && !slot.isPredicted())
                {
                    slots++;
                    valid += slot.getHeader().isValid() ? 1 : 0;
                }
            }

            System.out.println(entry.getKey() + " slots " + slots + " valid headers " + valid);
            assertTrue(slots >= 2800, entry.getKey() + " synced slots " + slots);
            assertTrue(valid >= slots * entry.getValue(), entry.getKey() + " valid headers " + valid + " of " + slots);
        }
    }

    /**
     * Calls, with the calling units, and data link frames other than the site broadcasts.
     */
    @Test
    void calls() throws Exception
    {
        File file = new File(DIRECTORY + "20250326_195615_856237500_extract_baseband.wav");
        Assumptions.assumeTrue(file.exists(), "OpenSky recording not available");
        int headers = 0, voice = 0, link = 0, broadcast = 0;
        java.util.Set<String> units = new java.util.TreeSet<>();

        for(MessagePackage messagePackage : new OpenSkyViewer.Processor(file).load(true))
        {
            if(messagePackage.getMessage() instanceof OpenSkyMessage slot)
            {
                if(slot.getCallHeader() != null)
                {
                    headers++;
                    units.add(slot.getCallHeader().formattedUnitId() + " " + slot.getCallHeader().alias());
                }

                voice += slot.getVoicePacket() != null ? 1 : 0;
                link += slot.getLinkFrames().size();
                broadcast += slot.getLinkMessages().stream().filter(OpenSkyBroadcast.class::isInstance).count();
            }
        }

        System.out.println("headers " + headers + " voice " + voice + " link " + link + " broadcast " + broadcast + " " +
            units);
        assertTrue(headers >= 120, "Call headers " + headers);
        assertTrue(voice >= 500, "Voice packets " + voice);
        assertTrue(broadcast >= 70, "Broadcasts " + broadcast);
        assertTrue(link > broadcast, "Link frames " + link);
        assertTrue(units.contains("214-200-0376 SPR-0376"), units.toString());
        assertTrue(units.size() == 9, units.toString());
    }

    /**
     * Decodes a recording
     * @param name of the recording
     * @param useDecoderMessages true for the decoder's slots, false to frame the demodulated bitstream
     * @return synced slots, slots without a sync, sync losses
     */
    private static int[] decode(String name, boolean useDecoderMessages) throws Exception
    {
        File file = new File(DIRECTORY + name);
        Assumptions.assumeTrue(file.exists(), "OpenSky recording not available");
        List<MessagePackage> packages = new OpenSkyViewer.Processor(file).load(useDecoderMessages);
        int[] counts = new int[4];

        for(MessagePackage messagePackage : packages)
        {
            if(messagePackage.getMessage() instanceof OpenSkyMessage slot)
            {
                counts[slot.isPredicted() ? 1 : 0]++;
                counts[3] += slot.getSyncErrors() > 0 && !slot.isPredicted() ? 1 : 0;
            }
            else if(messagePackage.getMessage() instanceof SyncLossMessage)
            {
                counts[2]++;
            }
        }

        System.out.println(name + (useDecoderMessages ? " decoder" : " bitstream") + " synced " + counts[0] + " predicted " + counts[1] + " sync losses " + counts[2] +
            " synced with errors " + counts[3]);
        return counts;
    }
}
