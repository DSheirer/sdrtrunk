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

package io.github.dsheirer.module.analyze;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.motorola.ConnectPlusNeighborReport;
import io.github.dsheirer.module.decode.dmr.message.data.lc.shorty.ConnectPlusControlChannel;
import io.github.dsheirer.module.decode.dmr.sync.DMRSyncPattern;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DataUnitID;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.LinkControlWord;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.standard.LCAdjacentSiteStatusBroadcast;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.standard.LCAdjacentSiteStatusBroadcastExplicit;
import io.github.dsheirer.module.decode.p25.phase1.message.tdu.TDULCMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.standard.osp.AdjacentStatusBroadcast;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.standard.osp.RFSSStatusBroadcast;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.DataUnitID;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.AdjacentStatusBroadcastExplicit;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.AdjacentStatusBroadcastExtendedExplicit;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.AdjacentStatusBroadcastImplicit;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.MacStructure;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Protocol details collected from messages
 */
class ProtocolDetailsTest
{
    @Test
    void reportsTheMostFrequentValueUnlessOneIsDecisive()
    {
        ProtocolDetails details = new ProtocolDetails(null);

        for(int x = 0; x < 20; x++)
        {
            details.add(ProtocolDetails.CHANNEL_TYPE, "Voice");
        }

        details.add(ProtocolDetails.CHANNEL_TYPE, "Control");
        assertEquals("Voice", details.getDetailValues().get(ProtocolDetails.CHANNEL_TYPE));

        //One Capacity Plus data revert message decides the channel type
        details.addDecisive(ProtocolDetails.CHANNEL_TYPE, CandidateFactory.ENHANCED_DATA_REVERT);
        details.add(ProtocolDetails.CHANNEL_TYPE, "Voice");
        assertEquals(CandidateFactory.ENHANCED_DATA_REVERT, details.getDetailValues().get(ProtocolDetails.CHANNEL_TYPE));

        details.clear();
        assertEquals(Map.of(), details.getDetailValues());
    }

    /**
     * A Connect Plus control channel sends its own site in the short link control and its neighbors' sites in the
     * neighbor report, which can be the more frequent of the two
     */
    @Test
    void connectPlusNeighborsAreNotTheSite()
    {
        ProtocolDetails details = new ProtocolDetails(null);
        CorrectedBinaryMessage neighbors = new CorrectedBinaryMessage(96);
        int[] sites = {30, 56, 62, 29, 68};

        for(int x = 0; x < sites.length; x++)
        {
            neighbors.load(16 + (x * 8), 8, sites[x]);
        }

        ConnectPlusNeighborReport report = new ConnectPlusNeighborReport(DMRSyncPattern.BASE_STATION_DATA, neighbors,
            null, null, 0, 1);
        assertEquals(5, report.getNeighbors().size());

        for(int x = 0; x < 3; x++)
        {
            details.add(report);
        }

        CorrectedBinaryMessage control = new CorrectedBinaryMessage(36);
        control.load(4, 12, 119);
        control.load(16, 8, 31);
        ConnectPlusControlChannel controlChannel = new ConnectPlusControlChannel(control, 0, 0);
        assertEquals(31, controlChannel.getSite().getValue());
        details.add(controlChannel);

        assertEquals(controlChannel.getSite().toString(), details.getDetailValues().get("Site"));
    }

    /**
     * P25 adjacent site messages carry a neighbor's identity, except for the NAC, which is from the site that sends it
     */
    @Test
    void p25NeighborsAreNotTheSite()
    {
        CorrectedBinaryMessage tsbk = new CorrectedBinaryMessage(96);
        tsbk.load(16, 8, 9);
        tsbk.load(28, 12, 0x2B2);
        tsbk.load(40, 8, 1);
        tsbk.load(48, 8, 30);
        assertNeighborIgnored(new AdjacentStatusBroadcast(P25P1DataUnitID.TRUNKING_SIGNALING_BLOCK_1, tsbk, 0x123, 0));

        CorrectedBinaryMessage lc = new CorrectedBinaryMessage(72);
        lc.load(8, 8, 9);
        lc.load(20, 12, 0x2B2);
        lc.load(32, 8, 1);
        lc.load(40, 8, 30);

        for(LinkControlWord word: List.of(new LCAdjacentSiteStatusBroadcast(lc),
            new LCAdjacentSiteStatusBroadcastExplicit(lc)))
        {
            assertNeighborIgnored(new TDULCMessage(new CorrectedBinaryMessage(288), 0x123, 0)
            {
                @Override
                public LinkControlWord getLinkControlWord()
                {
                    return word;
                }
            });
        }

        CorrectedBinaryMessage mac = new CorrectedBinaryMessage(200);
        mac.load(8, 8, 9);
        mac.load(20, 12, 0x2B2);
        mac.load(32, 8, 1);
        mac.load(40, 8, 30);

        for(MacStructure structure: List.of(new AdjacentStatusBroadcastImplicit(mac, 0),
            new AdjacentStatusBroadcastExplicit(mac, 0), new AdjacentStatusBroadcastExtendedExplicit(mac, 0)))
        {
            MacMessage message = new MacMessage(1, DataUnitID.UNSCRAMBLED_FACCH, mac, 0, structure);
            message.setNAC(0x123);
            assertNeighborIgnored(message);
            assertEquals("NAC", String.join(",", collect(message).keySet()));
        }
    }

    /**
     * The site's own status message still gives the system and site, among more frequent neighbor messages
     */
    @Test
    void p25SiteIsReportedAmongNeighbors()
    {
        CorrectedBinaryMessage neighbor = new CorrectedBinaryMessage(96);
        neighbor.load(28, 12, 0x2B2);
        neighbor.load(48, 8, 30);
        CorrectedBinaryMessage own = new CorrectedBinaryMessage(96);
        own.load(28, 12, 0x1A1);
        own.load(48, 8, 31);

        RFSSStatusBroadcast status = new RFSSStatusBroadcast(P25P1DataUnitID.TRUNKING_SIGNALING_BLOCK_1, own, 0x123, 0);
        AdjacentStatusBroadcast adjacent = new AdjacentStatusBroadcast(P25P1DataUnitID.TRUNKING_SIGNALING_BLOCK_1,
            neighbor, 0x123, 0);
        Map<String,String> details = collect(adjacent, adjacent, adjacent, status);
        assertEquals(status.getSite().toString(), details.get("Site"));
        assertEquals(status.getSystem().toString(), details.get("System"));
    }

    private static void assertNeighborIgnored(IMessage message)
    {
        //The message has to carry a site for the check to mean anything
        assertTrue(message.getIdentifiers().stream().anyMatch(id -> id.getForm() == Form.SITE));
        Map<String,String> details = collect(message);

        for(String label: List.of("WACN", "System", "Site", "LRA"))
        {
            assertNull(details.get(label), message.getClass() + " " + label);
        }
    }

    private static Map<String,String> collect(IMessage... messages)
    {
        ProtocolDetails details = new ProtocolDetails(null);

        for(IMessage message: messages)
        {
            details.add(message);
        }

        return details.getDetailValues();
    }
}
