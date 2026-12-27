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

package io.github.dsheirer.module.decode.dgps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.map.MapService;
import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.controller.channel.map.ChannelMapModel;
import io.github.dsheirer.module.decode.DecoderFactory;
import io.github.dsheirer.module.decode.dgps.message.DgpsFrame;
import io.github.dsheirer.module.decode.dgps.message.DgpsMessage;
import io.github.dsheirer.module.decode.dgps.message.StationPosition;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import io.github.dsheirer.module.survey.SurveyEntry;
import io.github.dsheirer.module.survey.SurveyPlaylist;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.settings.Settings;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DgpsDecoderStateTest
{
    @Test
    void surveyChannelPublishesDataAndPlotsOnlyCompletedPositions()
    {
        SurveyEntry entry = new SurveyEntry();
        entry.setProtocol("DGPS");
        entry.setFrequency(440_400_000L);
        var channel = SurveyPlaylist.createChannel(entry, "Test");
        assertInstanceOf(DecodeConfigDGPS.class, channel.getDecodeConfiguration());
        assertTrue(channel.getAuxDecodeConfiguration().getAuxDecoders().isEmpty());
        var modules = DecoderFactory.getPrimaryModules(new ChannelMapModel(), channel, new AliasModel(), new Settings(),
            null, null);
        assertEquals(1, modules.stream().filter(DgpsDecoder.class::isInstance).count());
        DgpsDecoderState state = modules.stream().filter(DgpsDecoderState.class::isInstance)
            .map(DgpsDecoderState.class::cast).findFirst().orElseThrow();
        List<DecoderStateEvent> stateEvents = new ArrayList<>();
        state.setDecoderStateListener(stateEvents::add);
        MapService map = new MapService(null, null);
        List<IDecodeEvent> events = new ArrayList<>();
        state.addDecodeEventListener(events::add);
        state.addDecodeEventListener(map);
        state.start();

        DgpsFrame frame = new DgpsFrame(BinaryMessage.loadHex("888EA0A6404060A48A8C404040E11304" +
            "0200940A0D030E88C58A8000E203F803"));
        state.receive(new DgpsMessage(1000, frame, frame.getMessages(), 13, null));
        assertEquals(1, events.size());
        assertEquals(State.DATA, stateEvents.getFirst().getState());
        assertEquals(DecodeEventType.DATA_PACKET, events.getFirst().getEventType());
        assertTrue(map.getPlottableEntityModel().getAll().isEmpty());

        StationPosition position = new StationPosition(BinaryMessage.loadHex(
            "02150D6E771D408CBCB3C0C340004188C58A8000E2"));
        state.receive(new DgpsMessage(2000, frame, frame.getMessages(), 13, position));
        assertEquals(2, events.size());
        PlottableDecodeEvent plot = assertInstanceOf(PlottableDecodeEvent.class, events.getLast());
        assertEquals(Protocol.DGPS, plot.getProtocol());
        assertEquals(DecodeEventType.GPS, plot.getEventType());
        assertEquals(2000, plot.getTimeStart());
        assertEquals(43.872469, plot.getLocation().getLatitude(), 0.000001);
        assertEquals(-78.713043, plot.getLocation().getLongitude(), 0.000001);
        assertEquals("DGPS REF 13", plot.getIdentifierCollection().getFromIdentifier().toString());
        assertEquals(1, map.getPlottableEntityModel().getAll().size());
    }
}
