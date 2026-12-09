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


package io.github.dsheirer.module.decode.tetra;

import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.alias.id.radio.Radio;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.tetra.identifier.TetraPseudoRadioIdentifier;
import io.github.dsheirer.module.decode.tetra.identifier.TetraRadioIdentifier;
import io.github.dsheirer.module.decode.tetra.message.TetraAddress;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmAddressType;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmAddressing;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmInfo;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmMessageFactory;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmSetup;
import io.github.dsheirer.module.decode.tetra.phy.TetraLogicalChannel;
import io.github.dsheirer.protocol.Protocol;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DMO call: the true calling party identity (TPNI) from DM-INFO becomes the call's FROM identifier, and pseudo SSI
 * source addresses are labelled
 */
public class TetraDirectModeCallingPartyTest
{
    private static final int GROUP = 100;
    private static final int SOURCE_ADDRESS = 6087104;
    private static final int CALLING_PARTY = 3025209;
    private static final int MCC = 901;
    private static final int MNC = 1;
    private static final int DM_INFO = 21;

    private long mTimestamp = 1_000_000;

    private TetraContext context()
    {
        mTimestamp += 57;
        return new TetraContext(mTimestamp, 1, 1, 1, TetraLogicalChannel.DM_SCH_S, TetraAddress.NONE, 0);
    }

    private DmSetup setup(DmAddressType sourceType)
    {
        //Group call flag is bit 22
        CorrectedBinaryMessage bits = CorrectedBinaryMessage.load(new TetraBits().add(0, 22).add(1, 1).pad(40));
        return new DmSetup(bits, context(), new DmAddressing(GROUP, SOURCE_ADDRESS, 0, DmMessageFactory.DM_SETUP, 0,
            DmAddressType.TRUE_SSI, sourceType));
    }

    private DmInfo info(int destination)
    {
        //Information type 0 (calling party TSI): MCC 10 bits, MNC 14 bits, SSI 24 bits
        CorrectedBinaryMessage bits = CorrectedBinaryMessage.load(new TetraBits().add(0, 3).add(MCC, 10).add(MNC, 14)
            .add(CALLING_PARTY, 24).toString());
        return new DmInfo(bits, context(), new DmAddressing(destination, 0, 0, DM_INFO, 0));
    }

    private static TetraRadioIdentifier from(IDecodeEvent event)
    {
        for(Identifier identifier : event.getIdentifierCollection().getIdentifiers())
        {
            if(identifier.getRole() == Role.FROM && identifier instanceof TetraRadioIdentifier radio)
            {
                return radio;
            }
        }

        return null;
    }

    @Test
    public void callingPartyReplacesPseudoSsi()
    {
        TetraDecoderState state = new TetraDecoderState(1, new TetraNetworkState());
        List<IDecodeEvent> events = new ArrayList<>();
        state.addDecodeEventListener(events::add);
        state.start();

        state.receive(setup(DmAddressType.PSEUDO_SSI));
        IDecodeEvent call = events.getLast();
        assertEquals(SOURCE_ADDRESS, from(call).getValue());
        assertInstanceOf(TetraPseudoRadioIdentifier.class, from(call));
        assertEquals("PSEUDO:" + SOURCE_ADDRESS, from(call).toString());
        assertEquals("DIRECT MODE", call.getDetails());

        //A DM-INFO for another destination isn't about this call
        state.receive(info(GROUP + 1));
        assertEquals(SOURCE_ADDRESS, from(events.getLast()).getValue());

        state.receive(info(GROUP));
        IDecodeEvent updated = events.getLast();
        assertEquals(call, updated);
        TetraRadioIdentifier caller = from(updated);
        assertNotNull(caller);
        assertFalse(caller.isPseudo());
        assertEquals(CALLING_PARTY, caller.getValue());
        assertEquals(MCC, caller.getMcc());
        assertEquals(MNC, caller.getMnc());
        assertEquals("DIRECT MODE", updated.getDetails());
        //The true identity carries the pseudo SSI, and equals the true identity without it
        assertEquals(SOURCE_ADDRESS, caller.getPseudoSsi());
        assertEquals(MCC + "." + MNC + "." + CALLING_PARTY + "/P" + SOURCE_ADDRESS, caller.toString());
        assertEquals(new TetraRadioIdentifier(CALLING_PARTY, MCC, MNC, Role.FROM), caller);

        //Later call signalling from the same source address continues the call with the calling party
        state.receive(setup(DmAddressType.PSEUDO_SSI));
        assertEquals(call, events.getLast());
        assertEquals(CALLING_PARTY, from(events.getLast()).getValue());
    }

    @Test
    public void callingPartyWithTrueSsi()
    {
        TetraDecoderState state = new TetraDecoderState(1, new TetraNetworkState());
        List<IDecodeEvent> events = new ArrayList<>();
        state.addDecodeEventListener(events::add);
        state.start();

        state.receive(setup(DmAddressType.TRUE_SSI));
        assertEquals("DIRECT MODE", events.getLast().getDetails());
        assertFalse(from(events.getLast()).isPseudo());
        state.receive(info(GROUP));
        assertEquals(CALLING_PARTY, from(events.getLast()).getValue());
        assertFalse(from(events.getLast()).hasPseudoSsi());
        assertEquals("DIRECT MODE SOURCE SSI:" + SOURCE_ADDRESS, events.getLast().getDetails());
    }

    @Test
    public void pseudoIdentityIsNeverAliased()
    {
        AliasList aliasList = new AliasList("test");
        Alias alias = new Alias("Radio " + SOURCE_ADDRESS);
        alias.addAliasID(new Radio(Protocol.TETRA, SOURCE_ADDRESS));
        aliasList.addAlias(alias);

        assertEquals(List.of(alias), aliasList.getAliases(new TetraRadioIdentifier(SOURCE_ADDRESS, 0, 0, Role.FROM)));
        assertTrue(aliasList.getAliases(new TetraPseudoRadioIdentifier(SOURCE_ADDRESS, Role.FROM)).isEmpty());

        //A true identity carrying a pseudo SSI is aliased by its true identity only
        Alias caller = new Alias("Caller");
        caller.addAliasID(new Radio(Protocol.TETRA, CALLING_PARTY));
        aliasList.addAlias(caller);
        assertEquals(List.of(caller), aliasList.getAliases(new TetraRadioIdentifier(CALLING_PARTY, MCC, MNC, Role.FROM,
            SOURCE_ADDRESS)));
    }

    @Test
    public void addressTypeDescriptions()
    {
        assertEquals(DmAddressType.PSEUDO_SSI, DmAddressType.fromValue(1));
        assertEquals(DmAddressType.NONE, DmAddressType.fromValue(2));
        assertFalse(DmAddressType.NONE.hasAddress());
        StringBuilder sb = new StringBuilder();
        DmAddressing.describe(sb, "FROM", 3418531, DmAddressType.PSEUDO_SSI);
        DmAddressing.describe(sb, "TO", 100, DmAddressType.TRUE_SSI);
        assertEquals(" FROM PSEUDO SSI:3418531 TO:100", sb.toString());
    }
}
