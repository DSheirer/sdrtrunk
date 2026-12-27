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

package io.github.dsheirer.module.decode.aprs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import io.github.dsheirer.filter.FilterSet;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.DecoderFactory;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.analog.DecodeConfigAnalog.Bandwidth;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * APRS decoder state, message filter and configuration tests
 */
public class APRSDecoderStateTest
{
    private final List<IDecodeEvent> mEvents = new ArrayList<>();
    private APRSDecoderState mState;

    @BeforeEach
    void setup()
    {
        mState = new APRSDecoderState();
        mState.addDecodeEventListener(mEvents::add);
    }

    private IDecodeEvent receive(String packet)
    {
        mState.receive(APRSTestPackets.message(packet));
        return mEvents.getLast();
    }

    private static String identifier(IDecodeEvent event, Role role)
    {
        List<Identifier> identifiers = event.getIdentifierCollection().getIdentifiers(role);
        return identifiers.isEmpty() ? null : identifiers.getFirst().toString();
    }

    @Test
    void position()
    {
        PlottableDecodeEvent event = assertInstanceOf(PlottableDecodeEvent.class,
            receive("N0CALL-9>APRS:!6253.52N/02739.47E>036/010"));
        assertEquals(DecodeEventType.GPS, event.getEventType());
        assertEquals(62.892, event.getLocation().getLatitude(), 1e-6);
        assertEquals(36, event.getHeading());
        assertEquals(18.52, event.getSpeed(), 1e-6);
        assertEquals("N0CALL-9", identifier(event, Role.FROM));
    }

    @Test
    void repeatedPacketIsOneEvent()
    {
        receive("N0CALL-9>APRS,WIDE1-1:>status");
        receive("N0CALL-9>APRS,DIGI*:>status");
        assertEquals(1, mEvents.size());
        receive("N0CALL-8>APRS,DIGI*:>status");
        assertEquals(2, mEvents.size());
        assertTrue(mState.getActivitySummary().contains("DIGI"));
        assertTrue(mState.getActivitySummary().contains("N0CALL-9"));
    }

    @Test
    void objectMessageAndThirdParty()
    {
        IDecodeEvent event = receive("N0CALL>APRS:;LEADER   *092345z4903.50N/07201.75W>088/036");
        assertEquals("LEADER", identifier(event, Role.FROM));
        assertTrue(event.getDetails().contains("BY:N0CALL"));
        event = receive("N0CALL>APRS::N1CALL   :Hello{1");
        assertEquals(DecodeEventType.TEXT_MESSAGE, event.getEventType());
        assertEquals("N1CALL", identifier(event, Role.TO));
        assertEquals("N0CALL", identifier(event, Role.FROM));
        event = receive("GATE>APRS:}N2CALL>APRS,TCPIP,GATE*:>hello");
        assertEquals(DecodeEventType.STATUS, event.getEventType());
        assertEquals("N2CALL", identifier(event, Role.FROM));
        assertTrue(event.getDetails().contains("GATEWAY:GATE"));
        assertTrue(event.getIdentifierCollection().getIdentifiers(Role.TO).isEmpty());
    }

    @Test
    void invalidMessageIsIgnored()
    {
        mState.receive(APRSTestPackets.message(APRSTestPackets.frame("N0CALL>APRS:>x"), false));
        assertTrue(mEvents.isEmpty());
    }

    @Test
    void filter()
    {
        FilterSet<IMessage> filters = new FilterSet<>("test");
        DecoderFactory.getMessageFilter(DecoderType.APRS).forEach(filters::addFilter);
        assertTrue(filters.passes(APRSTestPackets.message("N0CALL>APRS:>x")));
    }

    @Test
    void configuration() throws Exception
    {
        DecodeConfigAPRS config = assertInstanceOf(DecodeConfigAPRS.class,
            DecoderFactory.getDecodeConfiguration(DecoderType.APRS));
        assertEquals(Bandwidth.BW_25_0, config.getBandwidth());
        config.setBandwidth(Bandwidth.BW_12_5);
        assertEquals(Bandwidth.BW_12_5, ((DecodeConfigAPRS)DecoderFactory.copy(config)).getBandwidth());
        XmlMapper mapper = new XmlMapper();
        String xml = mapper.writeValueAsString(config);
        DecodeConfigAPRS read = assertInstanceOf(DecodeConfigAPRS.class, mapper.readValue(xml, DecodeConfiguration.class));
        assertEquals(Bandwidth.BW_12_5, read.getBandwidth());
        config.setBandwidth(null);
        assertEquals(Bandwidth.BW_25_0, config.getBandwidth());
    }
}
