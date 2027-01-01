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

import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeaderTest
{
    /** Header symbols 5 to 74 of a type B slot on DART 856.0625 MHz */
    private static final String HEADER_B = "3022031230002321213032223130310311030111312320100301021000023030300020";
    /** Header symbols 5 to 74 of a type A slot with voice, and sync symbol 11 at -3 */
    private static final String HEADER_A_VOICE =
        "0022030231002223000110223320031232303121213012210020322332023103121101";

    //Voice packet, and symbols 0 to 79 of slots, from Centerpoint Energy
    private static final String VOICE_CALL_5 =
        "fa0fb1fa134d9934db238532fbcd6aefbfc37de0252fcc57d2499fa51024b63d543ca85f071ab684" +
            "f24c8ea1a6a2cd";
    private static final String CENTERPOINT_VOICE =
        "22313302203023103031222301021010021213123023310020133013202200231321103321133111";
    /** The same header with the emergency bit set, and its parity calculated, because no emergency has been recorded */
    private static final String EMERGENCY_VOICE =
        "22313302203023133031222301021010023120333022211132122032232000221123111231033211";
    private static final String CENTERPOINT_ANNOUNCEMENT =
        "22313002203123113031222301021011232022010313030100203312231211102323221100000111";
    /** The idle header below with the emergency bit set, and its parity calculated */
    private static final String IDLE_BIT_SET =
        "22313002203123030222130203222303220013010300020002301211012120331012311103200200";
    private static final String CENTERPOINT_IDLE =
        "22313002203123000222130203222303222320200301121110310230022320321210303013300100";

    //Symbols 0 to 79 of consecutive slots, where the slot counter skips the numbers of active calls: call 7 on Centerpoint
    //Energy, and calls 14 and 15, in two timeslots, on DART
    private static final String[] COUNTER_SKIPS_7 = {
        "22313302203123000222130203222331030123233013313022220233333010220202033313333022",
        "22313002203123103031212101021103023310320331331010101323131013111020032132000210"};
    private static final String[] COUNTER_SKIPS_14_15 = {
        "22313002203123100222300011022112032221130330122130200013101321130210123002000011",
        "22313302203023100232301211021110000132003020103003131030301310101021223013333023"};
    //Consecutive slots of the second channel of site 7 of Centerpoint Energy, when it announces call 3 on the first channel, and
    //when it sends the end of call 4
    private static final String[] ANNOUNCES_3 = {
        "22313302203123113031210001021211231311333011020320212000221013102000322010033200",
        "22313002203123113031210001021220012002110331121130110313312230133131101301100110"};
    private static final String[] ENDS_4 = {
        "22313302203123000222130203222321212301203031110012113211033003012313020120233132",
        "22313002203123000222130203222301021322300302021200133331120111111003132203100032"};
    /** Voice slot on DART, with symbol 11 at +3 instead of -3 */
    private static final String VOICE_SLOT_OTHER_LEVEL =
        "22313302203323100222300001022103013313333011220321331000230020023213233333033110";

    private static int[] slot(String header)
    {
        int[] levels = OpenSkyTestSignal.slots(1, 5);

        for(int x = 0; x < header.length(); x++)
        {
            levels[Header.START + x] = header.charAt(x) - '0';
        }

        return levels;
    }

    private static void assertHeader(String expected, Header header)
    {
        for(int x = 0; x < expected.length(); x++)
        {
            assertEquals(expected.charAt(x) - '0', header.getLevel(Header.START + x), "symbol " +
                (Header.START + x));
        }
    }

    @Test
    void decodesReceivedHeader()
    {
        Header header = Header.decode(slot(HEADER_B));
        assertTrue(header.isValid());
        assertEquals(0, header.getDistance());
        assertEquals('B', header.getSlotType());
        assertFalse(header.isVoice());
        //Symbol 31 is +1 (digit 2) and symbol 30 is -1 (digit 1)
        assertEquals(9, header.getSuperframeSlot());
        assertHeader(HEADER_B, header);
    }

    @Test
    void decodesSlotType()
    {
        //A type A slot differs only at symbols 5, 40 and 41
        char[] a = HEADER_B.toCharArray();

        for(int position : new int[]{5, 40, 41})
        {
            a[position - Header.START] = (char)('0' + (3 - (a[position - Header.START] - '0')));
        }

        Header header = Header.decode(slot(new String(a)));
        assertTrue(header.isValid());
        assertEquals(0, header.getDistance());
        assertEquals('A', header.getSlotType());
        assertEquals(9, header.getSuperframeSlot());
    }

    @Test
    void decodesVoiceSlot()
    {
        Header header = Header.decode(slot(HEADER_A_VOICE));
        assertTrue(header.isValid());
        assertEquals(0, header.getDistance());
        assertEquals('A', header.getSlotType());
        assertTrue(header.isVoice());
        //Symbol 31 is +1 (digit 3) and symbol 30 is +3 (digit 2)
        assertEquals(14, header.getSuperframeSlot());
    }

    @Test
    void correctsSymbolErrors()
    {
        Random random = new Random(7);
        //Data symbols that carry changing bits
        int[] data = {11, 14, 15, 18, 21, 22, 23, 24, 25, 26, 28, 29, 30, 31, 32};

        for(int trial = 0; trial < 50; trial++)
        {
            int[] levels = slot(HEADER_B);
            Set<Integer> changed = new HashSet<>();

            //One level step of error in each of MAX_DISTANCE symbols: 2 in data symbols with changing bits, the rest in
            //other symbols, since the decoder corrects at most 3 data symbols
            while(changed.size() < Header.MAX_DISTANCE)
            {
                int position = changed.size() < 2 ? data[random.nextInt(data.length)] :
                    Header.START + random.nextInt(Header.LENGTH);

                if(changed.size() >= 2 && java.util.Arrays.stream(data).anyMatch(d -> d == position))
                {
                    continue;
                }

                if(changed.add(position))
                {
                    int level = levels[position];
                    levels[position] = level == 0 || (level < 3 && random.nextBoolean()) ? level + 1 : level - 1;
                }
            }

            Header header = Header.decode(levels);
            assertTrue(header.isValid(), "trial " + trial);
            assertEquals(Header.MAX_DISTANCE, header.getDistance(), "trial " + trial);
            assertHeader(HEADER_B, header);
        }
    }

    @Test
    void rejectsRandomContent()
    {
        for(int seed = 0; seed < 20; seed++)
        {
            assertFalse(Header.decode(OpenSkyTestSignal.slots(1, seed)).isValid());
        }
    }

    @Test
    void activeCall()
    {
        //Headers of voice slots, each with a voice packet that has the same call number
        assertCall("0022030231002223000010213300303202203102312020303132300310210232200012", 1, 2101, 1);
        assertCall("0022030230002223000200222022112013003122112300301013010221030120000211", 10, 2101, 2);
        assertEquals(0, Header.decode(slot(HEADER_B)).getCallNumber(), "Idle");
    }

    /** Headers of site 7 of Centerpoint Energy, which has two channels, during a call on the first channel */
    @Test
    void activeCallOnOtherChannel()
    {
        Header header = Header.decode(received(CENTERPOINT_VOICE));
        assertTrue(header.isValid());
        assertEquals(0, header.getDistance());
        assertEquals('B', header.getSlotType());
        assertEquals(5, header.getCallNumber());
        assertEquals(61018, header.getGroup());
        assertEquals(1, header.getCallChannel());
        assertEquals(1, header.getChannel());

        //The second channel announces the same call
        header = Header.decode(received(CENTERPOINT_ANNOUNCEMENT));
        assertTrue(header.isValid());
        assertEquals('A', header.getSlotType());
        assertEquals(5, header.getCallNumber());
        assertEquals(61018, header.getGroup());
        assertEquals(1, header.getCallChannel());
        assertEquals(2, header.getChannel());

        header = Header.decode(received(CENTERPOINT_IDLE));
        assertTrue(header.isValid());
        assertEquals(0, header.getCallNumber());
        assertEquals(31, header.getCallChannel());
        assertEquals(1024 + 7, header.getGroup());
        assertEquals(2, header.getChannel());
    }

    @Test
    void emergency()
    {
        Header header = Header.decode(received(EMERGENCY_VOICE));
        assertTrue(header.isValid());
        assertEquals(0, header.getDistance());
        assertTrue(header.isEmergency());
        //The other fields don't change
        assertEquals(5, header.getCallNumber());
        assertEquals(61018, header.getGroup());
        assertEquals(1, header.getCallChannel());
        assertTrue(header.isForCall(5));
        assertFalse(header.isCallAnnounced());
        assertTrue(header.isAmbePlus2());
        String text = new OpenSkyMessage(0, received(EMERGENCY_VOICE), 0, false).toString();
        assertTrue(text.contains(" ACTIVE CALL:5 GROUP:61018 CHANNEL INDEX:1 EMERGENCY"), text);

        assertFalse(Header.decode(received(CENTERPOINT_VOICE)).isEmergency());
        assertFalse(Header.decode(received(CENTERPOINT_ANNOUNCEMENT)).isEmergency());
        assertFalse(Header.decode(received(IDLE_BIT_SET)).isEmergency(), "Idle slots can have the bit set");
    }

    @Test
    void voiceSlot()
    {
        assertTrue(Header.decode(received(CENTERPOINT_VOICE)).isVoice());
        assertFalse(Header.decode(received(CENTERPOINT_ANNOUNCEMENT)).isVoice());
        assertFalse(Header.decode(received(CENTERPOINT_IDLE)).isVoice());
        Header header = Header.decode(received(VOICE_SLOT_OTHER_LEVEL));
        assertTrue(header.isValid());
        assertEquals(3, header.getLevel(11));
        assertEquals(6, header.getCallNumber());
        assertTrue(header.isVoice());
    }

    /** The slot counter skips the numbers of the calls that are active on the channel. */
    @Test
    void skippedCallNumbers()
    {
        Header previous = Header.decode(received(COUNTER_SKIPS_7[0]));
        Header header = Header.decode(received(COUNTER_SKIPS_7[1]));
        assertEquals(6, previous.getSuperframeSlot());
        assertEquals(8, header.getSuperframeSlot());
        assertEquals(7, header.getCallNumber());
        assertEquals(List.of(7), header.getSkippedCallNumbers(previous));

        Header first = Header.decode(received(COUNTER_SKIPS_14_15[0]));
        Header second = Header.decode(received(COUNTER_SKIPS_14_15[1]));
        assertEquals(13, first.getSuperframeSlot());
        assertEquals(14, first.getCallNumber());
        assertEquals(1, second.getSuperframeSlot());
        assertEquals(15, second.getCallNumber());
        assertEquals(List.of(14, 15), second.getSkippedCallNumbers(first));

        assertEquals(List.of(), header.getSkippedCallNumbers(first), "Slots are missing");
        assertEquals(List.of(), header.getSkippedCallNumbers(header), "The same slot");
        assertEquals(List.of(), header.getSkippedCallNumbers(null));
        assertEquals(List.of(), header.getSkippedCallNumbers(Header.decode(OpenSkyTestSignal.slots(1, 3))), "Not valid");
    }

    /** An announcement has the call's channel and number, in place of the sending channel's index and the slot counter. */
    @Test
    void callAnnouncement()
    {
        Header previous = Header.decode(received(ANNOUNCES_3[0]));
        Header header = Header.decode(received(ANNOUNCES_3[1]));
        assertEquals(2, previous.getChannel());
        assertFalse(previous.isCallAnnouncement());
        assertEquals(3, header.getCallNumber());
        assertEquals(61044, header.getGroup());
        assertEquals(1, header.getCallChannel());
        assertEquals(1, header.getChannel());
        assertTrue(header.isCallAnnouncement());
        assertTrue(header.isCallAnnounced());
        assertFalse(header.isForCall(3), "The call isn't on the sending channel");
        assertEquals(List.of(), header.getSkippedCallNumbers(previous));
        assertEquals(List.of(), previous.getSkippedCallNumbers(header));

        assertFalse(Header.decode(received(CENTERPOINT_VOICE)).isCallAnnouncement());
        assertFalse(Header.decode(received(CENTERPOINT_ANNOUNCEMENT)).isCallAnnouncement());
        assertTrue(Header.decode(received(CENTERPOINT_ANNOUNCEMENT)).isCallAnnounced());
        assertFalse(Header.decode(received(CENTERPOINT_VOICE)).isCallAnnounced());
        assertFalse(Header.decode(received(CENTERPOINT_IDLE)).isCallAnnouncement());

        String text = new OpenSkyMessage(0, received(ANNOUNCES_3[1]), 0, false).toString();
        assertTrue(text.startsWith("OPENSKY SLOT A CALL ANNOUNCEMENT ACTIVE CALL:3 GROUP:61044 CHANNEL INDEX:1 "), text);
    }

    /** The end of a call on another channel is only recognized once the sending channel's own index is known. */
    @Test
    void endedCall()
    {
        List<OpenSkyMessage> messages = new java.util.ArrayList<>();
        SlotAssembler assembler = new SlotAssembler(message -> messages.add((OpenSkyMessage)message));

        for(String symbols : List.of(ENDS_4[1], ENDS_4[0], ENDS_4[0], ENDS_4[0], ENDS_4[0], ENDS_4[1], ENDS_4[0]))
        {
            assembler.start(0, 0);

            for(int level : received(symbols))
            {
                assembler.receive(level, 0);
            }
        }

        assertEquals(List.of(0, 0, 0, 0, 0, 4, 0), messages.stream().map(OpenSkyMessage::getEndedCallNumber).toList());
        String text = messages.get(5).toString();
        assertTrue(text.startsWith("OPENSKY SLOT A ENDED CALL:4 CHANNEL INDEX:1 "), text);
    }

    /** The vocoder is in the header of the call's channel.  The other channel can have a call with the same number. */
    @Test
    void vocoder()
    {
        Header header = Header.decode(received(CENTERPOINT_VOICE));
        assertTrue(header.isAmbePlus2());
        assertTrue(header.isForCall(5));
        assertFalse(header.isForCall(6));
        Header announcement = Header.decode(received(CENTERPOINT_ANNOUNCEMENT));
        assertFalse(announcement.isForCall(5));
        assertFalse(Header.decode(received(CENTERPOINT_IDLE)).isForCall(0));

        //The first voice packet of the call
        VoicePacket voice = VoicePacket.parse(PacketCode.correct(HexFormat.of().parseHex(VOICE_CALL_5)));
        VocoderDetector detector = new VocoderDetector();
        detector.add(voice, null);
        assertEquals(VocoderDetector.Vocoder.UNKNOWN, detector.getVocoder());
        detector.add(voice, announcement);
        assertEquals(VocoderDetector.Vocoder.UNKNOWN, detector.getVocoder());
        detector.add(voice, header);
        assertEquals(VocoderDetector.Vocoder.AMBE_PLUS_2, detector.getVocoder());
        detector.reset();
        assertEquals(VocoderDetector.Vocoder.UNKNOWN, detector.getVocoder());
    }

    /** The codebook doesn't have this group, so the errors are corrected by the header code, and the type by majority. */
    @Test
    void correctsOtherGroups()
    {
        for(int position : new int[]{5, 40, 41})
        {
            int[] levels = received(CENTERPOINT_VOICE);
            levels[position] = 3 - levels[position];

            //Seven symbols of the code, which are three levels each
            for(int x = 0; x < 7; x++)
            {
                levels[43 + 3 * x] ^= 3;
            }

            Header header = Header.decode(levels);
            assertTrue(header.isValid());
            assertEquals('B', header.getSlotType());
            assertEquals(61018, header.getGroup());

            for(int x = 0; x < Header.LENGTH; x++)
            {
                assertEquals(CENTERPOINT_VOICE.charAt(Header.START + x) - '0',
                    header.getLevel(Header.START + x));
            }
        }
    }

    private static int[] received(String symbols)
    {
        int[] levels = OpenSkyTestSignal.slots(1, 5);

        for(int x = 0; x < symbols.length(); x++)
        {
            levels[x] = symbols.charAt(x) - '0';
        }

        return levels;
    }

    private static void assertCall(String levels, int number, int group, int channel)
    {
        Header header = Header.decode(slot(levels));
        assertTrue(header.isValid());
        assertEquals(number, header.getCallNumber());
        assertEquals(group, header.getGroup());
        assertEquals(channel, header.getCallChannel());
        assertEquals(channel, header.getChannel());
    }

    @Test
    void messageShowsHeader()
    {
        OpenSkyMessage message = new OpenSkyMessage(0, slot(HEADER_B), 0, false);
        assertTrue(message.toString().startsWith("OPENSKY SLOT B SF:09 "), message.toString());
        assertFalse(message.toString().contains("HEADER"), message.toString());
    }
}
