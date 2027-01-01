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

import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.alias.id.radio.Radio;
import io.github.dsheirer.alias.id.talkgroup.Talkgroup;
import io.github.dsheirer.audio.AudioSegment;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.channel.state.StateMachine;
import io.github.dsheirer.channel.state.StateMonitoringSquelchController;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.patch.PatchGroup;
import io.github.dsheirer.identifier.talkgroup.TalkgroupIdentifier;
import io.github.dsheirer.map.PlottableEntityModel;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import io.github.dsheirer.module.decode.opensky.identifier.OpenSkyPatchGroup;
import io.github.dsheirer.module.decode.opensky.identifier.OpenSkyTalkgroupIdentifier;
import io.github.dsheirer.module.decode.opensky.identifier.OpenSkyRadioIdentifier;
import io.github.dsheirer.module.decode.opensky.message.NeighborListBroadcast;
import io.github.dsheirer.module.decode.opensky.message.LinkMessage;
import io.github.dsheirer.module.decode.opensky.message.TalkgroupSetBroadcast;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.settings.Settings;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.IntStream;
import jmbe.frame.CorrectedAMBEFrame;
import jmbe.frame.ICorrectedFrame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Call headers, voice packets, link frames and call events, with packets from the DART recordings. */
class OpenSkyCallTest
{
    private static final String HEADER = "e588b0224523054dd940e6c7275b63883da949f2837f33198ffffffffffffffffff" +
        "75e1a716b6f72729710d69176bb";
    private static final String OTHER_HEADER = "e588b02801273d0dd82636c727536ac83da949f2837f33198ffffffffffffffffff" +
        "c5f3d16f9ed41b518976e267dc1";
    private static final String VOICE = "7a433d7acabeba63fb1199fba206626045882dc90aefcc68e8646fa6b093e83d55fe522a8414d99f3ed92f38169930";
    private static final String OTHER_VOICE = "168d302a16d2b046af22320b37536e189da949f2837f33198f110b970cee742459cbbf" +
        "1b0c767f7f78f93d7652c7f6";
    /** Completes the neighbor broadcast that starts in the control packet */
    private static final String CONTROL_END = "a28c311a7ad2b046add630a995f1ccba3f0beb5021dd91bb2db3a935ae4cd686fb6" +
        "fe59aa677fb947173866b73bfaf";
    //Three packets from calls with each vocoder
    private static final String OLDER_FRAMES = "c504365811a0 e954ba97a790 398e7b1c4180 3993a995c280 3865492dd1b0 386cb9b7a480 384c5b6951c0 b8b9494382e0 " +
        "d90aa3151810 e4d5a6c6aaa0 3849893f9c80 384ba9675310 384e88fb5aa0 b51ae2849c50 39086beb2510 d475a1379e00 " +
        "384845bfdb00 384c99353cb0";
    private static final String AMBE_PLUS_2_FRAMES = "d31926c781a1 d718ac75be32 9b1cadfb65b9 aedb85807226 5e9b32f9e979 e293a455089d 4ad348443bc2 ded715507a87 " +
        "f6db44c08d27 8ad8bdc13ca6 dee04f630784 ef638f149829 c362cfc427aa db62ce8631ab eea336c3883d 917d6de7009e " +
        "952c41a71aba 9f3bec51a81d";
    /** Voice for call 5, and symbols 0 to 78 of its slot, without and with the emergency bit */
    private static final String VOICE_CALL_5 = "fa0fb1fa134d9934db238532fbcd6aefbfc37de0252fcc57d2499fa51024b63d543" +
        "ca85f071ab684f24c8ea1a6a2cd";
    private static final String CALL_5_SLOT =
        "2231330220302310303122230102101002121312302331002013301320220023132110332113311";
    private static final String CALL_5_EMERGENCY_SLOT =
        "2231330220302313303122230102101002312033302221113212203223200022112311123103321";
    private static final String CONTROL = "aca7f0fa033a8de2ab9b82897b68ee249d981f812dc82a49ce1d0aa6a0ee74245b3" +
        "c7e9a67cdcaddf9dc92a78fdaf7";

    /** Symbols of consecutive slots with a site broadcast, and slot headers for a call on the other channel */
    private static final String OTHER_CHANNEL_SLOTS =
        "2231300220312310303122230102103020200130032330001310230301212300123032032000023210300112123200101312" +
        "0121210333300222323103102122200001200212222210023121020203120230110332213023111003322330001323222200" +
        "2130112003223033000211222023202001233131213210210002011302033003132000213311232122313302203123000222" +
        "1302032223202313021030120012330300112103000000003232101330021030011212320010131201212103333032223231" +
        "0310212220000120021222221002312102020312023011033221302311100002233000132000013201032103331220333300" +
        "3312020202002303221113121131103021212231121133122023310303132231300220312310303122230102100123020313" +
        "0311123010332001022321322322122100100310130101301110030223300203221312300002201122223030011312101000" +
        "1120100330212211123312131221032131003232033223132001033231130122313033111023022200102303030021312111" +
        "0212302020001132003010233301130032311303223133022031230002221302032223112031003330202222302003132201" +
        "0232311212103003312012220221111203020031031333323230301210112011323202123232102120201003300100202230" +
        "1223333003303031223000022300032001212030002112322000201332123332033322102303131103323211303021313221" +
        "2020313330031333030322313002203123103031222301021031221002000300211232021103231220013123023010300302" +
        "1213023010132021332321100132133001303123000231012222023223311333100212020212013313111100203030011310" +
        "0332233312103121300333330323112122330310123023312332023132232220133300011310100022000123122221123122" +
        "2231330220312300022213020322232121230120303111001211321103300301231302012023313330012123320320213323" +
        "2110013213303130312300022010221002230321220330020231313132101123033323321131032100022333121031213003" +
        "3333032311212233331012302331233202313223222013330031131010002200012312222112312222313002203123103031" +
        "2223010210032223100203003011130231110231312001123322213000133001212332032021332321100132133001303123" +
        "0002201022100223032122033002023131313210112303332332113103210332233312103121300333330323112122330310" +
        "123023312332023132232220133300011310100022000123122221123122";

    private static PacketCode.Result packet(String hex)
    {
        return PacketCode.correct(HexFormat.of().parseHex(hex));
    }

    @Test
    void callHeader()
    {
        CallHeader header = CallHeader.parse(packet(HEADER));
        assertEquals(new CallHeader(2101, "2142000376", "SPR-0376"), header);
        assertEquals("CALL TO:2101 FROM:214-200-0376 SPR-0376", header.toString());
        assertEquals(new CallHeader(2101, "2142000061", "LRV113B"),
            CallHeader.parse(packet(OTHER_HEADER)));
        assertNull(CallHeader.parse(packet(VOICE)));
        assertNull(CallHeader.parse(packet(CONTROL)));
        assertNull(CallHeader.parse(null));
        assertNull(CallHeader.parse(new PacketCode.Result(new byte[47], -1)));
    }

    /** The octets after the unit ID are the same in every call header. */
    @Test
    void callHeaderConstantOctets()
    {
        byte[] data = OpenSkyScrambler.unmask(packet(HEADER).packed(), OpenSkyScrambler.MAIN_OCTETS);
        assertNotNull(CallHeader.parseField(data));

        for(int octet = 15; octet < data.length; octet++)
        {
            byte[] changed = data.clone();
            changed[octet] ^= 1;
            assertNull(CallHeader.parseField(changed), "octet " + octet);
        }
    }

    @Test
    void radioIdentifier()
    {
        OpenSkyRadioIdentifier radio = OpenSkyRadioIdentifier.createFrom("9990010042");
        assertEquals(999, radio.getRegion());
        assertEquals(1, radio.getAgency());
        assertEquals(42, radio.getUnit());
        assertEquals("999-001-0042", radio.toString());
        assertEquals(radio, OpenSkyRadioIdentifier.createFrom("9990010042"));
        assertNotEquals(radio, OpenSkyRadioIdentifier.createFrom("2140010042"));

        //Aliases match the agency and unit
        AliasList aliases = new AliasList("OpenSky");
        Alias alias = new Alias("Unit 42");
        alias.addAliasID(new Radio(Protocol.OPENSKY, 10042));
        aliases.addAlias(alias);
        assertEquals(List.of(alias), aliases.getAliases(radio));
    }

    @Test
    void voicePacket()
    {
        VoicePacket voice = VoicePacket.parse(packet(VOICE));
        assertEquals(6, voice.getCallNumber());
        //Expected frames were calculated separately, from the documented layout
        String[] expected = "46a064b40f3a 1ea047f543aa 06a049c6c32b 82e05592b99a 76e04b525b90 cee041a7612c".split(" ");

        for(int x = 0; x < VoicePacket.FRAMES; x++)
        {
            assertEquals(expected[x], HexFormat.of().formatHex(voice.getFrame(x)));
        }

        assertEquals("VOICE CALL:" + voice.getCallNumber() + " FRAMES:" + String.join(" ", expected).toUpperCase(),
            voice.toString());
        VoicePacket silence = VoicePacket.parse(packet(OTHER_VOICE));
        assertEquals(11, silence.getCallNumber());

        for(int x = 0; x < VoicePacket.FRAMES; x++)
        {
            assertEquals("000000000000", HexFormat.of().formatHex(silence.getFrame(x)));
        }

        assertNull(VoicePacket.parse(packet(HEADER)));
        assertNull(VoicePacket.parse(packet(CONTROL)));
        assertNull(VoicePacket.parse(null));
    }

    @Test
    void linkFrames()
    {
        assertLink("AE137F", 5513, LinkFrame.Type.SABME, true, -1, -1, "");
        assertLink("1ACD53", 870, LinkFrame.Type.DISC, true, -1, -1, "");
        assertLink("0082C573", 8418, LinkFrame.Type.UA, true, -1, -1, "");
        assertLink("E0FB0105", 7293, LinkFrame.Type.RR, true, -1, 2, "");
        assertLink("02968D02014100000000", 9670, LinkFrame.Type.I, true, 1, 0, "4100000000");
        assertLink("03030F02A401", 0, LinkFrame.Type.UI, false, -1, -1, "0F02A401");
        HexFormat hex = HexFormat.of();
        assertNull(LinkFrame.parse(new byte[0]));
        assertNull(LinkFrame.parse(hex.parseHex("AE12")), "Address doesn't end");
        assertNull(LinkFrame.parse(hex.parseHex("AE13")), "No control field");
        assertNull(LinkFrame.parse(hex.parseHex("AE1301")), "No sequence number");
        assertNull(LinkFrame.parse(hex.parseHex("AE137F00")), "Information in a SABME frame");
        assertNull(LinkFrame.parse(hex.parseHex("AE1323")), "Unknown control field");
        LinkFrame broadcast = LinkFrame.parse(hex.parseHex("01032A204A1F02DA0700F20300"));
        assertEquals(LinkFrame.BROADCAST, broadcast.getTei());
        assertInstanceOf(NeighborListBroadcast.class, broadcast.getMessage());
        assertEquals("SITE 8010 NEIGHBORS [2010, 1010]", broadcast.toString());
    }

    private static void assertLink(String data, int tei, LinkFrame.Type type, boolean pollFinal, int send,
                                   int receive, String information)
    {
        LinkFrame frame = LinkFrame.parse(HexFormat.of().parseHex(data));
        assertNotNull(frame, data);
        assertEquals(tei, frame.getTei());
        assertEquals(type, frame.getType());
        assertEquals(pollFinal, frame.isPollFinal());
        assertEquals(send, frame.getSendSequence());
        assertEquals(receive, frame.getReceiveSequence());
        assertEquals(information, HexFormat.of().withUpperCase().formatHex(frame.getInformation()));
        assertEquals(information.isEmpty(), frame.getMessage() == null);
    }

    @Test
    void shortLinkFrameBetweenFlags()
    {
        ControlFramer framer = new ControlFramer();
        List<LinkFrame> frames = new ArrayList<>();
        //A zero is stuffed after five ones: the control octet 7F is 11111 0 11 0, least significant bit first
        for(char bit : ("01111110" + "01110101" + "11001000" + "111110110" + "01111110").toCharArray())
        {
            framer.receiveBit(bit - '0', frames);
        }

        assertEquals(1, frames.size());
        assertEquals("LINK TEI:5513 SABME P/F", frames.get(0).toString());
    }

    @Test
    void callEvents()
    {
        Calls calls = new Calls();
        //The header starts the call and the voice continues it, in one timeslot of four
        calls.feed(HEADER, null, null, null, VOICE, null, null, null, VOICE);
        assertEquals(1, calls.mEvents.size());
        IDecodeEvent event = calls.mEvents.get(0);
        assertEquals(DecodeEventType.CALL_GROUP, event.getEventType());
        assertEquals(Protocol.OPENSKY, event.getProtocol());
        assertEquals("CALL NUMBER:6 UNIT:SPR-0376", event.getDetails());
        IdentifierCollection identifiers = event.getIdentifierCollection();
        assertEquals(2101, identifiers.getToIdentifier().getValue());
        OpenSkyRadioIdentifier radio = assertInstanceOf(OpenSkyRadioIdentifier.class, identifiers.getFromIdentifier());
        assertEquals(2000376, radio.getValue());
        assertEquals("214-200-0376", radio.toString());
        assertFalse(identifiers.isTelephoneInterconnect());
        //A simultaneous call in another timeslot, without a header
        calls.feed(null, OTHER_VOICE, null, VOICE, null, OTHER_VOICE);
        assertEquals(2, calls.mEvents.size());
        assertEquals(DecodeEventType.CALL, calls.mEvents.get(1).getEventType());
        assertEquals("CALL NUMBER:11", calls.mEvents.get(1).getDetails());
        assertTrue(calls.mEvents.get(1).getTimeslot() != event.getTimeslot());
        //A header from another unit replaces the call
        calls.feed(null, OTHER_HEADER);
        assertEquals(3, calls.mEvents.size());
        assertEquals("NO VOICE UNIT:LRV113B", calls.mEvents.get(2).getDetails());
        assertTrue(calls.mStates.stream().anyMatch(s -> s.getActivitySummary().contains("214-200-0061 LRV113B")));
    }

    @Test
    void singleVoicePacketIsNotACall()
    {
        Calls calls = new Calls();
        calls.feed(null, VOICE, null, null, null, null, null, null, null);
        assertTrue(calls.mEvents.isEmpty());
        //Nor does a different call number in the middle of a call end the call
        calls.feed(VOICE, null, null, null, VOICE, null, null, null, OTHER_VOICE, null, null, null, VOICE);
        assertEquals(1, calls.mEvents.size());
        assertEquals("CALL NUMBER:6", calls.mEvents.get(0).getDetails());
    }

    /** Slots of a Centerpoint Energy channel that announces a call on the site's other channel */
    @Test
    void callOnOtherChannel()
    {
        Calls calls = new Calls();
        BitstreamFramer framer = new BitstreamFramer(calls::receive, 0);

        for(char level : OTHER_CHANNEL_SLOTS.toCharArray())
        {
            framer.receive(Slot.toDibit(level - '0'));
        }

        assertTrue(calls.mEvents.stream().noneMatch(e -> e.getEventType() == DecodeEventType.CALL_GROUP));
        String summary = calls.mStates.getFirst().getActivitySummary();
        assertTrue(summary.contains("CHANNEL 364 (857.3375 MHz) CALL NUMBER:5 GROUP:61018"), summary);
    }

    /** A call to a talkgroup set is a patch group call, with the aliases of the set and of its talkgroups. */
    @Test
    void callToTalkgroupSet()
    {
        Calls calls = new Calls();
        calls.feed(HEADER, null, null, null, VOICE);
        IDecodeEvent event = calls.mEvents.get(0);
        assertEquals(DecodeEventType.CALL_GROUP, event.getEventType());

        //The set is received during the call.  Another set doesn't change the call.
        calls.receive(link(2101, 1120, 1420));
        calls.receive(link(61018, 1110));
        calls.feed(null, null, VOICE);
        assertEquals(1, calls.mEvents.size());
        assertPatch(event, 2101, 1120, 1420);

        //The next call has the set's current talkgroups from the start
        calls.receive(link(2101, 1120));
        calls.receive(new SyncLossMessage(calls.mTimestamp, 100, Protocol.OPENSKY));
        calls.feed(null, null, null, HEADER);
        assertEquals(2, calls.mEvents.size());
        assertPatch(calls.mEvents.get(1), 2101, 1120);
        assertPatch(event, 2101, 1120, 1420);

        AliasList aliases = new AliasList("OpenSky");
        Alias member = new Alias("Member");
        member.addAliasID(new Talkgroup(Protocol.OPENSKY, 1120));
        aliases.addAlias(member);
        assertEquals(List.of(member), aliases.getAliases(event.getIdentifierCollection().getToIdentifier()));
        Alias set = new Alias("Set");
        set.addAliasID(new Talkgroup(Protocol.OPENSKY, 2101));
        aliases.addAlias(set);
        assertEquals(List.of(set, member), aliases.getAliases(event.getIdentifierCollection().getToIdentifier()));
    }

    private static void assertPatch(IDecodeEvent event, int group, Integer... talkgroups)
    {
        assertEquals(DecodeEventType.CALL_PATCH_GROUP, event.getEventType());
        IdentifierCollection identifiers = event.getIdentifierCollection();
        assertEquals(1, identifiers.getIdentifiers(Role.TO).size());
        PatchGroup patchGroup = assertInstanceOf(OpenSkyPatchGroup.class, identifiers.getToIdentifier()).getValue();
        assertEquals(group, patchGroup.getPatchGroup().getValue());
        assertEquals(List.of(talkgroups), patchGroup.getPatchedTalkgroupIdentifiers().stream()
            .map(TalkgroupIdentifier::getValue).toList());
        assertEquals("214-200-0376", identifiers.getFromIdentifier().toString());
    }

    /** Talkgroup set broadcast in a slot without a packet */
    private OpenSkyMessage link(int group, int... talkgroups)
    {
        StringBuilder hex = new StringBuilder(String.format("01032A28%02X%02X21800000%02X", group & 0xFF, group >> 8,
            talkgroups.length));

        for(int talkgroup : talkgroups)
        {
            hex.append(String.format("02%02X%02X", talkgroup & 0xFF, talkgroup >> 8));
        }

        LinkFrame frame = LinkFrame.parse(HexFormat.of().parseHex(hex));
        assertInstanceOf(TalkgroupSetBroadcast.class, frame.getMessage());
        return linkFrame(frame);
    }

    @Test
    void mixedPatchDestinations()
    {
        Calls calls = new Calls();
        calls.receive(linkFrame(LinkFrame.parse(HexFormat.of().parseHex("01032A28350821800000020260040100D600C80179"))));
        calls.feed(HEADER, null, null, null, VOICE);
        IDecodeEvent event = calls.mEvents.getFirst();
        assertPatch(event, 2101, 1120);
        var patch = assertInstanceOf(OpenSkyPatchGroup.class, event.getIdentifierCollection().getToIdentifier());
        var radios = patch.getValue().getPatchedRadioIdentifiers();
        assertEquals(1, radios.size());
        assertEquals(Role.TO, radios.getFirst().getRole());
        assertEquals("214-200-0377", radios.getFirst().toString());
    }

    @Test
    void withdrawOnlyMatchingSetRevision()
    {
        Calls calls = new Calls();
        calls.receive(link(2101, 1120, 1420));
        calls.feed(HEADER, null, null, null, VOICE);
        IDecodeEvent event = calls.mEvents.getFirst();
        assertPatch(event, 2101, 1120, 1420);

        //The current set has control 0x21 (sequence 1). Ignore another group and a stale sequence.
        calls.receive(linkFrame(LinkFrame.parse(HexFormat.of().parseHex("01032A29360821"))));
        calls.receive(linkFrame(LinkFrame.parse(HexFormat.of().parseHex("01032A29350820"))));
        calls.feed(null, null, VOICE);
        assertPatch(event, 2101, 1120, 1420);

        //Same sequence, different upper flags. Duplicate withdrawals are harmless.
        calls.receive(linkFrame(LinkFrame.parse(HexFormat.of().parseHex("01032A29350881"))));
        calls.receive(linkFrame(LinkFrame.parse(HexFormat.of().parseHex("01032A29350881"))));
        calls.feed(null, null, VOICE);
        assertEquals(DecodeEventType.CALL_GROUP, event.getEventType());
        assertInstanceOf(OpenSkyTalkgroupIdentifier.class, event.getIdentifierCollection().getToIdentifier());
    }

    /** Sets that Centerpoint Energy site 7 replaced and withdrew on December 29, 2026.  Two have the same sequence. */
    @Test
    void recordedSetRemovals()
    {
        Calls calls = new Calls();
        receiveBroadcasts(calls,
            "2A285AEE218000000C02560402820502E605024A0602120702F20302D80402AE06021E0502DA07027607023E08",
            "2A28A8EE208000000D026004028C0502F00502540602FC03021C0702E20402B80602320A02E407022805028007024808",
            "2A28A7EE2180000002028913028A13");
        assertSets(calls, 61018, 61095, 61096);
        receiveBroadcasts(calls, "2A29A8EE20");
        assertSets(calls, 61018, 61095);
        receiveBroadcasts(calls,
            "2A2861EE228000000D026004028C0502540602F005021C0702FC0302320A02B80602E20402280502E407024808028007");
        assertSets(calls, 61018, 61025, 61095);
        receiveBroadcasts(calls, "2A295AEE21");
        assertSets(calls, 61025, 61095);
        receiveBroadcasts(calls, "2A2961EE22");
        assertSets(calls, 61095);
    }

    private void receiveBroadcasts(Calls calls, String... broadcasts)
    {
        for(String broadcast : broadcasts)
        {
            calls.receive(linkFrame(LinkFrame.parse(HexFormat.of().parseHex("0103" + broadcast))));
        }
    }

    /** Checks the talkgroup sets in the activity summary, which only the first timeslot has */
    private static void assertSets(Calls calls, Integer... groups)
    {
        String summary = calls.mStates.getFirst().getActivitySummary();
        String sets = summary.substring(summary.indexOf("\nTalkgroup sets") + 1,
            summary.indexOf("\nLast calls on other channels"));
        assertEquals(List.of(groups), sets.lines().skip(1).map(set -> Integer.valueOf(set.trim().split(" ")[0]))
            .toList());
    }

    /** The site sends a unit's frame again until the unit acknowledges it, which isn't another registration. */
    @Test
    void repeatedUnitFrames()
    {
        //Frames that Centerpoint Energy sent to TEI 3622: an accept, the next message, and the accept again
        String accept = "0003073100000A6A400B050202586B02000A690200016A01146408073100000A6A000A65022E2067000100";
        Calls calls = new Calls();
        calls.receive(unitFrame(1000, 3622, 28, 28, false, accept));
        assertRegistrations(calls, 1);
        calls.receive(unitFrame(1262, 3622, 29, 29, false, "000B6800094907960D00007FFF00"));
        calls.receive(unitFrame(1554, 3622, 28, 29, false, accept));
        //Repeats with the poll bit, every five seconds
        calls.receive(unitFrame(6554, 3622, 28, 29, true, accept));
        calls.receive(unitFrame(11554, 3622, 28, 29, true, accept));
        assertRegistrations(calls, 1);

        //Another unit with the same sequence number, and the next registration of the first unit
        calls.receive(unitFrame(12000, 3623, 28, 28, false, accept));
        assertRegistrations(calls, 2);
        calls.receive(unitFrame(601_000, 3622, 30, 30, false, accept));
        assertRegistrations(calls, 3);

        //The sequence numbers start again with a new data link
        calls.receive(linkFrame(602_000, frame(3622, "7F")));
        calls.receive(unitFrame(603_000, 3622, 30, 0, false, accept));
        assertRegistrations(calls, 4);

        //The same frame long after isn't a repeat, since the sequence numbers wrap
        calls.receive(unitFrame(603_001 + OpenSkyDecoderState.REPEAT_INTERVAL, 3622, 30, 0, false, accept));
        assertRegistrations(calls, 5);

        //Sign off
        calls.receive(unitFrame(640_000, 3622, 31, 1, false, "000B68000449079C00"));
        calls.receive(unitFrame(645_000, 3622, 31, 1, true, "000B68000449079C00"));
        assertEquals(1, calls.mEvents.stream().filter(e -> e.getEventType() == DecodeEventType.DEREGISTER).count());
    }

    private static void assertRegistrations(Calls calls, int count)
    {
        assertEquals(count, calls.mEvents.stream().filter(e -> e.getEventType() == DecodeEventType.REGISTER).count());
        assertTrue(calls.mStates.getFirst().getActivitySummary().contains("\nData registrations " + count + "\n"));
    }

    /** Frame to a unit, with the control field and information in hexadecimal */
    private static LinkFrame frame(int tei, String content)
    {
        return LinkFrame.parse(HexFormat.of().parseHex(String.format("%02X%02X", tei >> 7 << 2 | 2, (tei & 0x7F) << 1 | 1) +
            content));
    }

    private OpenSkyMessage unitFrame(long timestamp, int tei, int send, int receive, boolean poll, String information)
    {
        LinkFrame frame = frame(tei, String.format("%02X%02X", send << 1, receive << 1 | (poll ? 1 : 0)) + information);
        assertEquals(tei, frame.getTei());
        assertEquals(send, frame.getSendSequence());
        return linkFrame(timestamp, frame);
    }

    private OpenSkyMessage linkFrame(LinkFrame frame)
    {
        return linkFrame(1000, frame);
    }

    private OpenSkyMessage linkFrame(long timestamp, LinkFrame frame)
    {
        return new OpenSkyMessage(timestamp, OpenSkyTestSignal.slots(1, 5), 0, false)
        {
            @Override
            public List<LinkFrame> getLinkFrames()
            {
                return List.of(frame);
            }

            @Override
            public List<LinkMessage> getLinkMessages()
            {
                return frame.getMessage() == null ? List.of() : List.of(frame.getMessage());
            }

            @Override
            public boolean isContiguous()
            {
                return true;
            }
        };
    }

    @Test
    void callsEndAfterTimeoutAndSyncLoss()
    {
        Calls calls = new Calls();
        calls.feed(HEADER, null, null, null, VOICE, null, null, null, VOICE);
        assertEquals(1, calls.mEvents.size());
        calls.feed(new String[27]);
        calls.feed(HEADER);
        assertEquals(2, calls.mEvents.size());
        calls.receive(new SyncLossMessage(calls.mTimestamp, 100, Protocol.OPENSKY));
        calls.feed(null, null, null, HEADER);
        assertEquals(3, calls.mEvents.size());
    }

    @Test
    void ambeFrame()
    {
        long frame = Long.parseLong("46a064b40f3a", 16);
        //The 42-bit group, then the 6-bit group, and the bit that isn't sent
        String bits = Long.toBinaryString(1L << 48 | frame).substring(1);
        bits = bits.substring(6) + bits.substring(0, 6) + "0";
        CorrectedAMBEFrame corrected = CorrectedAMBEFrame.correct(AmbeFrame.convert(frame));
        assertEquals(0, corrected.getErrorCountTotal());
        assertEquals(Integer.parseInt(bits.substring(0, 12), 2), corrected.getC0().getInt(0, 11));
        assertEquals(Integer.parseInt(bits.substring(12, 24), 2), corrected.getC1().getInt(0, 11));
        assertEquals(Integer.parseInt(bits.substring(24, 35), 2), corrected.getC2().getInt(0, 10));
        assertEquals(Integer.parseInt(bits.substring(35), 2), corrected.getC3().getInt(0, 13));
        assertFalse(AmbeFrame.isSilence(frame));
        assertTrue(AmbeFrame.isSilence(0));
        assertTrue(AmbeFrame.isSilence(Long.parseLong("03e0157c0000", 16)), "Fill after the speech");
    }

    @Test
    void vocoder()
    {
        assertEquals(VocoderDetector.Vocoder.OLDER, vocoder(OLDER_FRAMES));
        assertEquals(VocoderDetector.Vocoder.AMBE_PLUS_2, vocoder(AMBE_PLUS_2_FRAMES));
        VocoderDetector detector = new VocoderDetector();

        for(int x = 0; x < 100; x++)
        {
            detector.add(x < 50 ? 0 : 1);
        }

        assertEquals(VocoderDetector.Vocoder.UNKNOWN, detector.getVocoder(), "Silence and repeated frames");
    }

    /** One header with the emergency bit identifies the call as an emergency, until the call ends. */
    @Test
    void emergencyCall()
    {
        Calls calls = new Calls();
        calls.mHeader = CALL_5_SLOT;
        calls.feed(VOICE_CALL_5, null, null, null, VOICE_CALL_5);
        assertEquals(1, calls.mEvents.size());
        IDecodeEvent event = calls.mEvents.get(0);
        assertEquals("CALL NUMBER:5", event.getDetails());
        assertEquals(61018, event.getIdentifierCollection().getToIdentifier().getValue());
        calls.mHeader = CALL_5_EMERGENCY_SLOT;
        calls.feed(null, null, VOICE_CALL_5);
        assertEquals("EMERGENCY CALL NUMBER:5", event.getDetails());
        assertEquals(DecodeEventType.CALL_GROUP, event.getEventType());
        calls.mHeader = CALL_5_SLOT;
        calls.feed(null, null, VOICE_CALL_5);
        assertEquals("EMERGENCY CALL NUMBER:5", event.getDetails());
        //The next call, after this one times out
        calls.feed(new String[27]);
        calls.feed(VOICE_CALL_5, null, null, null, VOICE_CALL_5);
        assertEquals(2, calls.mEvents.size());
        assertEquals("CALL NUMBER:5", calls.mEvents.get(1).getDetails());
    }

    private static VocoderDetector.Vocoder vocoder(String frames)
    {
        VocoderDetector detector = new VocoderDetector();
        String[] split = frames.split(" ");

        for(int x = 0; x < split.length; x++)
        {
            assertEquals(x < 16 ? VocoderDetector.Vocoder.UNKNOWN : detector.getLikely(), detector.getVocoder());
            detector.add(Long.parseLong(split[x], 16));
        }

        return detector.getVocoder();
    }

    @Test
    void siteLocation()
    {
        PlottableEntityModel map = new PlottableEntityModel(new AliasModel());
        Calls calls = new Calls();
        calls.mStates.forEach(state -> state.addDecodeEventListener(event -> {
            if(event instanceof PlottableDecodeEvent plottable)
            {
                map.receive(plottable);
            }
        }));
        //The call's unit isn't the source of the location
        calls.feed(HEADER, CONTROL, CONTROL_END);
        List<PlottableDecodeEvent> events = calls.locations();
        assertEquals(1, events.size(), "One timeslot sends the location");
        assertEquals(DecodeEventType.GPS, events.get(0).getEventType());
        assertEquals(1, map.getAll().size());
        assertEquals("OpenSky Site 2010", map.getAll().get(0).getIdentifier().toString());
        assertEquals(32.7799, map.getAll().get(0).getLatestPosition().getLatitude(), 1E-6);
        assertEquals(-96.8023, map.getAll().get(0).getLatestPosition().getLongitude(), 1E-6);
        calls.feed(CONTROL, CONTROL_END);
        assertEquals(1, calls.locations().size(), "Unchanged location");
        calls.mTimestamp += OpenSkyDecoderState.LOCATION_INTERVAL;
        calls.feed(CONTROL, CONTROL_END);
        assertEquals(2, calls.locations().size());
        assertEquals(1, map.getAll().size());
    }

    @Test
    void audio()
    {
        //The third voice packet determines the vocoder
        AudioCalls calls = new AudioCalls();
        calls.feed(HEADER, null, null, null, VOICE, null, null, null, VOICE);
        assertEquals(0, calls.mAudio.mFrames);
        calls.feed(null, null, VOICE);
        assertEquals(18, calls.mAudio.mFrames);
        calls.feed(null, null, VOICE);
        assertEquals(24, calls.mAudio.mFrames);
        assertEquals(1, calls.mSegments.size());
        assertFalse(calls.mSegments.get(0).isComplete());
        assertEquals(2101, calls.mSegments.get(0).getIdentifierCollection().getToIdentifier().getValue());
        assertEquals(2000376, calls.mSegments.get(0).getIdentifierCollection().getFromIdentifier().getValue());
        //The call times out
        calls.feed(new String[27]);
        assertTrue(calls.mSegments.get(0).isComplete());
        assertEquals(2101, calls.mSegments.get(0).getIdentifierCollection().getToIdentifier().getValue());
        //A call without a header includes the packet that came before it was confirmed, and it's too short to be certain
        calls.feed(null, null, VOICE, null, null, null, VOICE);
        assertEquals(24, calls.mAudio.mFrames);
        calls.feed(new String[27]);
        assertEquals(36, calls.mAudio.mFrames);
        assertEquals(2, calls.mSegments.size());
        assertTrue(calls.mSegments.get(1).isComplete());
        assertNull(calls.mSegments.get(1).getIdentifierCollection().getToIdentifier());
    }

    /** Adds an audio module for the timeslot of the first packet, without a JMBE library */
    private static class AudioCalls extends Calls
    {
        private final List<AudioSegment> mSegments = new ArrayList<>();
        private TestAudioModule mAudio;

        @Override
        protected void receive(IMessage message)
        {
            if(mAudio == null && message instanceof OpenSkyMessage slot && slot.getCallHeader() != null)
            {
                mAudio = new TestAudioModule(slot.getTimeslot());
                mAudio.setAudioSegmentListener(mSegments::add);
                OpenSkyDecoderState state = mStates.get(slot.getTimeslot() - 1);
                StateMachine machine = new StateMachine(slot.getTimeslot(), State.MULTI_CHANNEL_ACTIVE_STATES);
                machine.setFadeTimeoutBufferMilliseconds(100000);
                StateMonitoringSquelchController squelch = new StateMonitoringSquelchController(slot.getTimeslot());
                squelch.setSquelchStateListener(mAudio.getSquelchStateListener());
                machine.addListener(squelch);
                state.setDecoderStateListener(event -> machine.setState(event.getState()));
                state.setIdentifierUpdateListener(mAudio.getIdentifierUpdateListener());
            }

            super.receive(message);

            if(mAudio != null)
            {
                mAudio.receive(message);
            }
        }
    }

    private static class TestAudioModule extends OpenSkyAudioModule
    {
        private int mFrames;

        private TestAudioModule(int timeslot)
        {
            super(new Settings(), new AliasList("OpenSky"), timeslot);
        }

        @Override
        protected boolean hasAudioCodec()
        {
            return true;
        }

        @Override
        protected float[] getAudio(byte[] frame, ICorrectedFrame correctedFrame)
        {
            assertEquals(9, frame.length);
            mFrames++;
            return new float[160];
        }
    }

    /** Feeds packets, one for each slot, through the slot assembler to the decoder state. */
    private static class Calls
    {
        protected final List<OpenSkyDecoderState> mStates = IntStream.rangeClosed(1, 4).mapToObj(OpenSkyDecoderState::new)
            .toList();
        private final List<IDecodeEvent> mEvents = new ArrayList<>();
        private final SlotAssembler mAssembler = new SlotAssembler(this::receive);
        private int[] mSlot = slot(0);
        private int mCount;
        private long mTimestamp = 1000;
        /** Symbols that start each slot with a packet, or null for random content */
        private String mHeader;

        private Calls()
        {
            for(OpenSkyDecoderState state : mStates)
            {
                state.addDecodeEventListener(event -> {
                    if(mEvents.stream().noneMatch(e -> e == event))
                    {
                        mEvents.add(event);
                    }
                });
                state.start();
            }
        }

        private List<PlottableDecodeEvent> locations()
        {
            return mEvents.stream().filter(PlottableDecodeEvent.class::isInstance).map(PlottableDecodeEvent.class::cast)
                .toList();
        }

        protected void receive(IMessage message)
        {
            mStates.forEach(state -> state.receive(message));
        }

        /** Adds slots that end with each packet, or with random content for null. */
        protected void feed(String... packets)
        {
            for(String packet : packets)
            {
                int[] next = slot(mCount + 1);

                if(packet != null)
                {
                    place(HexFormat.of().parseHex(packet), mSlot, next);

                    for(int x = 0; mHeader != null && x < mHeader.length(); x++)
                    {
                        next[x] = mHeader.charAt(x) - '0';
                    }
                }

                mAssembler.start(0, mTimestamp);

                for(int level : mSlot)
                {
                    mAssembler.receive(level, mTimestamp);
                }

                mTimestamp += 29;
                mSlot = next;
                mCount++;
            }

            //Complete the last packet's slot
            mAssembler.start(0, mTimestamp);

            for(int level : mSlot)
            {
                mAssembler.receive(level, mTimestamp);
            }

            mTimestamp += 29;
            mSlot = slot(++mCount);
        }

        private static int[] slot(int number)
        {
            int[] levels = OpenSkyTestSignal.slots(1, 1000 + number);
            levels[Slot.TYPE] = number % 2 == 0 ? 0 : 3;
            return levels;
        }

        private static void place(byte[] packed, int[] previous, int[] current)
        {
            int position = 0;

            for(int[] range : new int[][]{{183, 185}, {186, 215}, {217, 249}, {251, 280}})
            {
                position = place(packed, position, previous, range);
            }

            for(int[] range : new int[][]{{79, 110}, {113, 145}, {147, 180}})
            {
                position = place(packed, position, current, range);
            }

            assertEquals(4 * packed.length, position);
        }

        private static int place(byte[] packed, int position, int[] slot, int[] range)
        {
            for(int x = range[0]; x < range[1]; x++, position++)
            {
                slot[x] = (packed[position / 4] >>> (6 - 2 * (position % 4))) & 3;
            }

            return position;
        }
    }
}
