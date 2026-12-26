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

package io.github.dsheirer.module.decode.ysf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import io.github.dsheirer.module.decode.ysf.message.YSFMessage;
import io.github.dsheirer.module.decode.ysf.message.YSFMessageFactory;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Call and GPS events from the YSF decoder state.
 */
public class YSFDecoderStateTest
{
    @Test
    void callEventFromHeaderThroughTerminator()
    {
        YSFDecoderState state = new YSFDecoderState();
        List<IDecodeEvent> events = new ArrayList<>();
        List<DecoderStateEvent> stateEvents = new ArrayList<>();
        state.addDecodeEventListener(events::add);
        state.setDecoderStateListener(stateEvents::add);

        YSFMessageProcessor processor = new YSFMessageProcessor();
        processor.setMessageListener(state::receive);
        YSFMessageFactory factory = new YSFMessageFactory();
        long timestamp = 1_000_000;

        for(String payload : new String[]{YSFTestVectors.KD0WY_HEADER, YSFTestVectors.KD0WY_DT1,
            YSFTestVectors.KD0WY_DT2, YSFTestVectors.KD0WY_TERMINATOR})
        {
            for(YSFMessage message : factory.create(CorrectedBinaryMessage.loadHex(payload), null, timestamp))
            {
                processor.receive(message);
            }

            timestamp += 100;
        }

        IDecodeEvent call = events.stream().filter(e -> e.getEventType() == DecodeEventType.CALL).findFirst()
            .orElseThrow();
        Identifier to = call.getIdentifierCollection().getToIdentifier();
        assertNotNull(to);
        assertEquals(0, to.getValue());
        assertEquals(Form.TALKGROUP, to.getForm());
        Identifier from = call.getIdentifierCollection().getIdentifier(IdentifierClass.USER, Form.CALLSIGN, Role.FROM);
        assertNotNull(from);
        assertTrue(call.getDetails().contains("REPEATER:KD0WY/R"), call.getDetails());
        assertEquals(1_000_000, call.getTimeStart());
        assertEquals(1_000_300, call.getTimeEnd());

        List<PlottableDecodeEvent> gps = events.stream().filter(PlottableDecodeEvent.class::isInstance)
            .map(PlottableDecodeEvent.class::cast).toList();
        assertEquals(1, gps.size());
        assertEquals(41.497, gps.get(0).getLocation().getLatitude(), 0.0001);

        assertTrue(stateEvents.stream().anyMatch(e -> e.getEvent() == DecoderStateEvent.Event.END));
        assertFalse(state.getIdentifierCollection().getIdentifiers().stream()
            .anyMatch(i -> i.getIdentifierClass() == IdentifierClass.USER), "Call identifiers cleared at call end");
    }
}
