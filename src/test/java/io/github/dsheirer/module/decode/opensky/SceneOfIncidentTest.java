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

package io.github.dsheirer.module.decode.opensky;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.sample.Listener;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Scene of incident mode, with slots from a recording of a vehicle repeater.  Two levels, 0 to 3, per digit. */
class SceneOfIncidentTest
{
    /** Consecutive slots at the start of an encrypted call from a radio with a unit ID, sent by the vehicle */
    private static final String[] VEHICLE_CALL = {
        "adc28de12a16d2b16c3133cf5f411e81145bf4321c463e542649c3ac2bac75f845ef5d" +
            "d6822d2e82bd5614a4ce3eb813aeb4884c2edb031bcac95a9cdf08420337d76c1de1ad",
        "adf28de22a16d2bc5de3cc26053a1eaee0c837da1c463e542649c3acebac75f845ef5d" +
            "d6822d2e82bd5614a4ce03b685202a16d2b047eaf22320a6a0bff10e3da949f2837f33",
        "adc28de22a16d0f465f33d15c060b4a86aadec0066063e542649c3ac2bac75bfdfbe81" +
            "fd02a69acad6896fc7503eb813aeb4884c2edb031bcac95a9cdf08420337d76c1de1ad",
        "adf28de22e3692b07298c9016b0fcedad6334fde1c463e542649c3acebac75f845ef5d" +
            "d6822d2e82bd5614a4ce03b685202a16d2b047eaf22320a6a0bff10e3da949f2837f33",
        "adc28de22e3693b073a43c1990472954c77a982066063e542649c3ac2bac75bfdfbe81" +
            "fd02a69acad6896fc7503eb813aeb4884c2edb031bcac95a9cdf08420337d76c1de1ad",
        "adf28de22a16d2bc5de3cc26053a1eaee0c837da1c463e542649c3acebac75f845ef5d" +
            "d6822d2e82bd5614a4ce03b685202a16d2b047eaf22320a6a0bff10e3da949f2837f33",
        "adc28de22a16d0f465f33d15c060b4a86aadec0066063e542649c3ac2bac75bfdfbe81" +
            "fd02a69acad6896fc7503eb813aeb4884c2edb031bcac95a9cdf08420337d76c1de1ad",
        "adf28de22e3692b07298c9016b0fcedad6334fde1c463e542649c3acebac75f845ef5d" +
            "d6822d2e82bd5614a4ce02b48a302aa0a70af3e5d7ede3fd312759cc48be8ef5837f33",
        "adc28ce22e3693b0617a337f012be78b268d300a6d4d749d121dbb8c1a2e58860c5a9a" +
            "4803402293e805f1b6573eb813aeb4884c2edb031bcac95a9cdf08420337d76c1de1ad",
        "adf28de22a16d2bc5de3cc26053a1eaee0c837da1c463e542649c3acebac75f845ef5d" +
            "d6822d2e82bd5614a4ce02b48a969341d313efc6166f140c680488cf6cec0e09837f33",
        "adc28ce22a16d0f4772d3273510c7a778b5a44296d57b8807b97cd0c3dc95fd7accdd5" +
            "84c139a1439a3c0329593eb813aeb4884c2edb031bcac95a9cdf08420337d76c1de1ad"};
    /** Consecutive slots at the start of an encrypted call without a unit ID.  A radio sends the type A slots. */
    private static final String[] RADIO_CALL = {
        "adf28de22a16d2bc5de3cc26053a1eaee0c837da1c463e542649c3acebac75f845ef5d" +
            "d6822d2e82bd5614a4ce02b489302a16d2b047eaf22320b37536e18c9da949f2837f33",
        "05c09fe62a16d0f466a33945b2bd9bbb1a966806cc63c6736f10d86c2981d8f070b7e1" +
            "8e40fd93cb7862a571b63eb813aeb4884c2edb031bcac95a9cdf08420337d76c1de1ad",
        "adf28de22e3692b07298c9016b0fcedad6334fde1c463e542649c3acebac75f845ef5d" +
            "d6822d2e82bd5614a4ce03b685202a16d2b047eaf2238a19df9c4b0e3da949f2837f33",
        "05c09de62e3693b0424431d4d00397fde1af2c2866063e542649c3ac2bac75be1de297" +
            "52814e8348e890b2c7db3eb813aeb4884c2edb031bcac95a9cdf08420337d76c1de1ad",
        "adf28de22a16d2bc5de3cc26053a0eaee0c837da1c463e542649c3acebac75f845ef5d" +
            "d6822d2e82bd5614a4ce03b685202a16d2b047eaf2238a19df9c4b0e3da949f2837f33",
        "05c09de62a16d0f4541330d880240a014c78580866063e542649c3ac2bac75be1de297" +
            "52814e8348e890b2c7db3eb813aeb4884c2edb031bcac95a9cdf08420337d76c0de1ad",
        "adf28de22e3692b03298c9006b0fcedad6334fde0c423e542649c3acebac35f801ef5d" +
            "d6822d2e82bd5604a4ce02b48a302ae2f740efddcdb48d97364fa7cfe36e5c08837f33",
        "01c09ce62e3693b0109a3eb2406f5922005880039f634b484a0d353c38d3e4cf300ba2" +
            "ec80307f8a837b8e5d903eb803aeb4884c2edb030bcac95a9cdf08020337d76c0de0ad",
        "adf28de22a16d2bc5de3cc26053a1eaee0c837da1c463e542649c3acebac75f845ef5d" +
            "d6822d2e82bd5614a4ce02b48a14b8ddffa8bbebf8b896fbf0f4220f03955a39837f33",
        "05c09ce62a16d0f446cd3fbe1148c4dead8ff02048a43e187dddfd5c29b46896a7413f" +
            "1f4113ce63b4febc929c3eb813aeb4884c2edb031bcac95a9cdf08420337d76c1de1ad",
        "adf28de22e3692b07298c9016b0fcedad6334fde1c463e542649c3acebac75f845ef5d" +
            "d6822d2e82bd5614a4ce02b48a14b8bdfc76cfc3f55726767289d48e5f114545837f33",
        "05c09ce62e3693b0509a3eb2416f5922005884037f04756d805ccc8c33d99c1f739887" +
            "d742e18fdbf549ce5dff3eb813aeb4884c2edb031bcac95a9cdf08420337d76c1de1ad"};
    /** Symbols 0 to 79 of a network slot with the alternate sync */
    private static final String NETWORK_ALTERNATE_SYNC =
        "00113302203123000222130203222302220313033033021023111110332032231210022022133122";

    private static List<OpenSkyMessage> decode(String[] slots, Listener<IMessage> listener)
    {
        List<OpenSkyMessage> messages = new ArrayList<>();
        BitstreamFramer framer = new BitstreamFramer(message -> {
            listener.receive(message);

            if(message instanceof OpenSkyMessage slot)
            {
                messages.add(slot);
            }
        }, 0);

        //The last slot is complete once the framer has the next sync span
        for(char digit : (String.join("", slots) + "0".repeat(Slot.SYNC_SPAN)).toCharArray())
        {
            int levels = Character.digit(digit, 16);
            framer.receive(Slot.toDibit(levels >> 2));
            framer.receive(Slot.toDibit(levels & 3));
        }

        return messages;
    }

    private static List<IDecodeEvent> events(String[] slots)
    {
        List<IDecodeEvent> events = new ArrayList<>();
        List<OpenSkyDecoderState> states = new ArrayList<>();

        for(int timeslot = 1; timeslot <= OpenSkyMessage.TIMESLOTS; timeslot++)
        {
            OpenSkyDecoderState state = new OpenSkyDecoderState(timeslot);
            state.addDecodeEventListener(event -> {
                if(events.stream().noneMatch(e -> e == event))
                {
                    events.add(event);
                }
            });
            state.start();
            states.add(state);
        }

        decode(slots, message -> states.forEach(state -> state.receive(message)));
        return events;
    }

    @Test
    void vehicleSlots()
    {
        List<OpenSkyMessage> messages = decode(VEHICLE_CALL, message -> {});
        assertEquals(VEHICLE_CALL.length, messages.size());

        for(OpenSkyMessage message : messages)
        {
            assertTrue(message.isSceneOfIncident());
            assertTrue(message.getHeader().isSceneOfIncident());
            assertFalse(message.getHeader().isRadio());
            assertEquals(0, message.getSyncErrors());
            assertFalse(message.isPredicted());
            //These bits are set in every call, and don't have the same meanings as on a network
            assertFalse(message.getHeader().isEmergency());
            assertFalse(message.toString().contains("LOCAL TALKER"));
            //Two timeslots, one for each slot type
            assertEquals(message.getHeader().getSlotType() == 'A' ? 1 : 2, message.getTimeslot());
        }

        assertEquals("OPENSKY SLOT A SOI SF:01 CALL TO:67 FROM:005-456-7304", messages.get(2).toString());
    }

    @Test
    void radioSlots()
    {
        List<OpenSkyMessage> messages = decode(RADIO_CALL, message -> {});
        assertEquals(RADIO_CALL.length, messages.size());

        for(OpenSkyMessage message : messages)
        {
            boolean radio = message.getHeader().getSlotType() == 'A';
            assertTrue(message.getHeader().isValid());
            assertEquals(radio, message.getHeader().isRadio());
            assertFalse(message.isPredicted());

            if(radio)
            {
                assertEquals(0x270, message.getHeader().getUplinkEcho());
            }
        }

        CallHeader header = messages.get(3).getCallHeader();
        assertEquals(67, header.group());
        assertFalse(header.hasUnit());
        assertEquals("CALL TO:67 FROM:UNKNOWN", header.toString());
        assertEquals(1, header.identifiers().size());
    }

    @Test
    void voice()
    {
        List<OpenSkyMessage> messages = decode(RADIO_CALL, message -> {});
        VoicePacket silence = messages.get(1).getVoicePacket();
        assertTrue(silence.isSceneOfIncident());
        assertFalse(silence.isEncrypted());
        assertEquals(3, silence.getFrameCount());
        assertEquals("VOICE CALL:8 FRAMES:000000000000 000000000000 000000000000", silence.toString());
        VoicePacket encrypted = messages.get(7).getVoicePacket();
        assertTrue(encrypted.isEncrypted());
        assertEquals("ENCRYPTED VOICE CALL:8 FRAMES:0183A52FD915 03A7D8E2067A 04B997492A5F", encrypted.toString());
        //Idle and call header packets aren't voice
        assertNull(messages.get(0).getVoicePacket());
        assertNull(messages.get(3).getVoicePacket());
    }

    @Test
    void callEvents()
    {
        List<IDecodeEvent> events = events(VEHICLE_CALL);
        assertEquals(1, events.size());
        IDecodeEvent event = events.getFirst();
        assertEquals(DecodeEventType.CALL_GROUP_ENCRYPTED, event.getEventType());
        assertEquals("ENCRYPTED SOI", event.getDetails());
        assertEquals(67, event.getIdentifierCollection().getToIdentifier().getValue());
        assertEquals("005-456-7304", event.getIdentifierCollection().getFromIdentifier().toString());

        events = events(RADIO_CALL);
        assertEquals(1, events.size());
        assertEquals(DecodeEventType.CALL_GROUP_ENCRYPTED, events.getFirst().getEventType());
        assertNotNull(events.getFirst().getIdentifierCollection().getToIdentifier());
        assertNull(events.getFirst().getIdentifierCollection().getFromIdentifier());
    }

    /** A network slot can have the alternate sync, and it isn't from a radio. */
    @Test
    void alternateSyncOnNetwork()
    {
        int[] levels = OpenSkyTestSignal.slots(1, 5);

        for(int x = 0; x < NETWORK_ALTERNATE_SYNC.length(); x++)
        {
            levels[x] = NETWORK_ALTERNATE_SYNC.charAt(x) - '0';
        }

        Header header = Header.decode(levels);
        assertTrue(header.isValid());
        assertTrue(header.hasAlternateSync());
        assertFalse(header.isRadio());
        assertFalse(header.isSceneOfIncident());
        assertFalse(header.hasUplinkEcho());
        assertEquals(0, Slot.countAlternateSyncErrors(levels, false));
    }

    /** Only the sync of the known mode is accepted. */
    @Test
    void syncs()
    {
        int[] levels = OpenSkyTestSignal.slots(1, 5);
        assertEquals(0, Slot.countSyncErrors(levels, 0, Slot.NETWORK_SYNC));
        assertEquals(2, Slot.countSyncErrors(levels, 0, Slot.SOI_SYNC));
        assertEquals(0, Slot.countSyncErrors(levels, 0, Slot.ANY_SYNC));
    }
}
