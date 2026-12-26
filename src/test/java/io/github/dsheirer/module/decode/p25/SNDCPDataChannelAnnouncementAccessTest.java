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

package io.github.dsheirer.module.decode.p25;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.event.ActivitySummary;
import io.github.dsheirer.module.decode.p25.phase1.Modulation;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DataUnitID;
import io.github.dsheirer.module.decode.p25.phase1.P25P1NetworkConfigurationMonitor;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.standard.osp.SNDCPDataChannelAnnouncementExplicit;
import io.github.dsheirer.module.decode.p25.phase2.P25P2NetworkConfigurationMonitor;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.DataUnitID;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.SNDCPDataChannelAnnouncement;
import org.junit.jupiter.api.Test;

/**
 * SNDCP data channel announcement (TSBK 0x16 / MAC 0xD6): the channel fields are only valid when the AA bit is set
 * (TIA-102.AABC-D 5.2.7).
 */
public class SNDCPDataChannelAnnouncementAccessTest
{
    //MAC 0xD6: AA=0 RA=1, both channel fields $FFFF, DAC 1
    private static final String MAC_REQUESTED_ONLY = "D60040FFFFFFFF0001";
    //MAC 0xD6: AA=1 RA=1, Channel (T) 1-100, Channel (R) $FFFF, DAC 1
    private static final String MAC_AUTONOMOUS = "D600C01064FFFF0001";
    //MAC 0xD6: AA=0 RA=0
    private static final String MAC_NOT_AVAILABLE = "D60000FFFFFFFF0001";

    //TSBK 0x16 captures from #2777: AA=1 RA=1 with Channel (T) 0-1289, and AA=0 RA=1 with both channel fields $FFFF
    private static final String TSBK_AUTONOMOUS = "160000C00509FFFF0001115F";
    private static final String TSBK_REQUESTED_ONLY = "96000040FFFFFFFF0001BBFF";

    private static CorrectedBinaryMessage load(String hex)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(hex.length() * 4);

        for(int x = 0; x < hex.length(); x++)
        {
            int nibble = Character.digit(hex.charAt(x), 16);

            for(int bit = 0; bit < 4; bit++)
            {
                if((nibble & (0x8 >> bit)) != 0)
                {
                    message.set(x * 4 + bit);
                }
            }
        }

        return message;
    }

    private static SNDCPDataChannelAnnouncement mac(String hex)
    {
        return new SNDCPDataChannelAnnouncement(load(hex), 0);
    }

    private static SNDCPDataChannelAnnouncementExplicit tsbk(String hex)
    {
        return new SNDCPDataChannelAnnouncementExplicit(P25P1DataUnitID.TRUNKING_SIGNALING_BLOCK_1, load(hex), 0x3C0, 0L);
    }

    @Test
    void macWithoutAutonomousAccessHasNoChannel()
    {
        SNDCPDataChannelAnnouncement announcement = mac(MAC_REQUESTED_ONLY);
        assertTrue(announcement.getChannels().isEmpty());
        assertTrue(announcement.getIdentifiers().isEmpty());
        assertFalse(announcement.toString().contains("CHAN:"), announcement.toString());
        assertTrue(announcement.toString().contains("REQUESTED-ACCESS"), announcement.toString());
    }

    @Test
    void macWithAutonomousAccessHasChannel()
    {
        SNDCPDataChannelAnnouncement announcement = mac(MAC_AUTONOMOUS);
        assertEquals(1, announcement.getChannels().size());
        assertEquals(1, announcement.getIdentifiers().size());
        assertTrue(announcement.toString().contains("CHAN:1-100"), announcement.toString());
    }

    @Test
    void macWithNeitherAccessSaysNotAvailable()
    {
        SNDCPDataChannelAnnouncement announcement = mac(MAC_NOT_AVAILABLE);
        assertTrue(announcement.toString().contains("DATA SERVICE NOT AVAILABLE"), announcement.toString());
    }

    private static String summary(P25P1NetworkConfigurationMonitor monitor)
    {
        ActivitySummary summary = new ActivitySummary("test");
        monitor.addActivitySummary(summary);
        return summary.toString();
    }

    private static String summary(P25P2NetworkConfigurationMonitor monitor)
    {
        ActivitySummary summary = new ActivitySummary("test");
        monitor.addActivitySummary(summary);
        return summary.toString();
    }

    @Test
    void phase1SummaryListsDataChannelOnlyWithAutonomousAccess()
    {
        P25P1NetworkConfigurationMonitor monitor = new P25P1NetworkConfigurationMonitor(Modulation.C4FM);
        monitor.process(tsbk(TSBK_AUTONOMOUS));
        assertTrue(summary(monitor).contains("FDMA Data (Current)"), summary(monitor));

        //Data service withdrawn from autonomous access: the channel row goes away
        monitor.process(tsbk(TSBK_REQUESTED_ONLY));
        assertFalse(summary(monitor).contains("FDMA Data (Current)"), summary(monitor));
        assertFalse(summary(monitor).contains("15-4095"), summary(monitor));
    }

    @Test
    void phase2SummaryListsDataChannelOnlyWithAutonomousAccess()
    {
        P25P2NetworkConfigurationMonitor monitor = new P25P2NetworkConfigurationMonitor();
        CorrectedBinaryMessage autonomous = load(MAC_AUTONOMOUS);
        monitor.processMacMessage(new MacMessage(1, DataUnitID.UNSCRAMBLED_FACCH, autonomous, 0L,
            new SNDCPDataChannelAnnouncement(autonomous, 0)));
        assertTrue(summary(monitor).contains("Data"), summary(monitor));
        assertTrue(summary(monitor).contains("1-100"), summary(monitor));

        CorrectedBinaryMessage requested = load(MAC_REQUESTED_ONLY);
        monitor.processMacMessage(new MacMessage(1, DataUnitID.UNSCRAMBLED_FACCH, requested, 0L,
            new SNDCPDataChannelAnnouncement(requested, 0)));
        assertFalse(summary(monitor).contains("15-4095"), summary(monitor));
        assertFalse(summary(monitor).contains("1-100"), summary(monitor));
    }
}
