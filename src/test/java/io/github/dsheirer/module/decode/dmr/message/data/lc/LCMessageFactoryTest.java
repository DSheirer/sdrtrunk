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

package io.github.dsheirer.module.decode.dmr.message.data.lc;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.dmr.DMRCrcMaskManager;
import io.github.dsheirer.module.decode.dmr.bptc.BPTCBase;
import io.github.dsheirer.module.decode.dmr.message.data.lc.full.FullLCMessage;
import io.github.dsheirer.module.decode.dmr.message.data.lc.full.GroupVoiceChannelUser;
import io.github.dsheirer.module.decode.dmr.message.data.lc.full.motorola.MotorolaRasGroupVoiceChannelUser;
import io.github.dsheirer.module.decode.dmr.message.data.lc.full.motorola.MotorolaGroupVoiceChannelUser;
import io.github.dsheirer.module.decode.dmr.message.data.lc.full.motorola.MotorolaUnitToUnitVoiceChannelUser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JUnit tests for the full link control validity flag set by the link control message factory.
 */
public class LCMessageFactoryTest
{
    //RS(12,9) CRC masks for voice header and terminator full link control, DMR AI spec.
    private static final int VOICE_HEADER_MASK = 0x96;
    private static final int TERMINATOR_MASK = 0x99;
    private static final int[] CHECKSUM_5 = {72, 73, 74, 75, 76};

    //DMR RS(12,9) GF(256) field and generator, used only to build valid test codewords.
    private static final int PRIMITIVE_POLYNOMIAL = 0x11D;
    private static final int[] GENERATOR = {0x40, 0x38, 0x0e, 0x01};
    private static final int[] EXP = new int[255];
    private static final int[] LOG = new int[256];

    static
    {
        int value = 1;

        for(int i = 0; i < 255; i++)
        {
            EXP[i] = value;
            LOG[value] = i;
            value <<= 1;

            if(value >= 256)
            {
                value ^= PRIMITIVE_POLYNOMIAL;
            }
        }
    }

    private static int multiply(int a, int b)
    {
        return (a == 0 || b == 0) ? 0 : EXP[(LOG[a] + LOG[b]) % 255];
    }

    /**
     * Systematic RS(12,9) parity for the 9 message symbols, matching RS_12_9_DMR.
     */
    private static int[] parity(int[] data)
    {
        int[] checksum = new int[3];

        for(int i = 0; i < 9; i++)
        {
            int feedback = data[i] ^ checksum[0];
            checksum[0] = checksum[1] ^ multiply(GENERATOR[2], feedback);
            checksum[1] = checksum[2] ^ multiply(GENERATOR[1], feedback);
            checksum[2] = multiply(GENERATOR[0], feedback);
        }

        return checksum;
    }

    /**
     * 96-bit full link control (voice header or terminator) with valid, masked RS(12,9) parity.
     */
    private static CorrectedBinaryMessage fullLc(int[] data, int mask)
    {
        int[] checksum = parity(data);
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(96);

        for(int i = 0; i < 9; i++)
        {
            message.setByte(i * 8, (byte)data[i]);
        }

        for(int i = 0; i < 3; i++)
        {
            message.setByte((9 + i) * 8, (byte)(checksum[i] ^ mask));
        }

        return message;
    }

    /**
     * 77-bit embedded full link control with a valid 5-bit checksum (TS 102 361-1 B.3.11).
     */
    private static CorrectedBinaryMessage embeddedLc(int[] data)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(77);
        int sum = 0;

        for(int i = 0; i < 9; i++)
        {
            message.setByte(i * 8, (byte)data[i]);
            sum += data[i];
        }

        message.setInt(sum % 31, CHECKSUM_5);
        return message;
    }

    /**
     * 77-bit embedded full link control whose 5-bit checksum leaves the residual, as BPTC delivers it with the
     * corrected bit count (BPTCBase.ERRORS_NOT_CORRECTED when BPTC can't correct it).
     */
    private static CorrectedBinaryMessage embeddedLc(int[] data, int residual, int correctedBitCount)
    {
        CorrectedBinaryMessage message = embeddedLc(data);
        message.setInt(message.getInt(CHECKSUM_5) ^ residual, CHECKSUM_5);
        message.setCorrectedBitCount(correctedBitCount);
        return message;
    }

    //Standard group voice channel user: FLCO 0, FID 0, service options 0, group 0x001234, source 0x56789A
    private static int[] groupVoice()
    {
        return new int[]{0x00, 0x00, 0x00, 0x00, 0x12, 0x34, 0x56, 0x78, 0x9A};
    }

    private static FullLCMessage decode(CorrectedBinaryMessage message, boolean isTerminator)
    {
        return new LCMessageFactory(new DMRCrcMaskManager(false)).createFull(message, 0L, 0, isTerminator);
    }

    /**
     * Error-free link control is valid on the first decode: voice header and terminator (RS(12,9)) and embedded
     * (5-bit checksum).
     */
    @Test
    public void cleanLinkControlIsValid()
    {
        FullLCMessage header = decode(fullLc(groupVoice(), VOICE_HEADER_MASK), false);
        assertTrue(header.isValid(), "Clean voice header link control should be valid");
        assertInstanceOf(GroupVoiceChannelUser.class, header);

        FullLCMessage terminator = decode(fullLc(groupVoice(), TERMINATOR_MASK), true);
        assertTrue(terminator.isValid(), "Clean terminator link control should be valid");

        FullLCMessage embedded = decode(embeddedLc(groupVoice()), false);
        assertTrue(embedded.isValid(), "Clean embedded link control should be valid");
    }

    /**
     * Link control that fails error detection is invalid: three RS(12,9) symbol errors (beyond its single symbol
     * correction) and a 5-bit checksum mismatch.
     */
    @Test
    public void corruptLinkControlIsInvalid()
    {
        CorrectedBinaryMessage header = fullLc(groupVoice(), VOICE_HEADER_MASK);

        for(int symbol : new int[]{2, 5, 8})
        {
            header.setByte(symbol * 8, (byte)(header.getByte(symbol * 8) ^ 0xFF));
        }

        assertFalse(decode(header, false).isValid(), "Uncorrectable voice header link control should be invalid");

        CorrectedBinaryMessage embedded = embeddedLc(groupVoice());
        embedded.setByte(24, (byte)(embedded.getByte(24) ^ 0x01));
        assertFalse(decode(embedded, false).isValid(), "Embedded link control with a bad checksum should be invalid");
    }

    /**
     * Motorola FLCO 32 (RAS) is FLCO 0 with the 0x20 bit set, with a 24-bit talkgroup and source.  Bytes from an
     * encrypted call on a Capacity Max site with RAS (lwvmobile/dsd-fme#384): the voice header carries FLCO 0 and the
     * embedded link control FLCO 32, with the IDs of the call's grant, talkgroup 5790916 and source 2720633.
     */
    @Test
    public void motorolaOpcode32Has24BitIds()
    {
        FullLCMessage header = decode(fullLc(new int[]{0x00, 0x10, 0x40, 0x58, 0x5C, 0xC4, 0x29, 0x83, 0x79},
                VOICE_HEADER_MASK), false);
        assertEquals(LCOpcode.FULL_MOTOROLA_GROUP_VOICE_CHANNEL_USER, header.getOpcode());
        MotorolaGroupVoiceChannelUser group = assertInstanceOf(MotorolaGroupVoiceChannelUser.class, header);
        assertTrue(group.isValid());
        assertEquals(5790916, group.getTalkgroup().getValue());
        assertEquals(2720633, group.getRadio().getValue());

        FullLCMessage embedded = decode(embeddedLc(new int[]{0x20, 0x10, 0x40, 0x58, 0x5C, 0xC4, 0x29, 0x83, 0x79}),
                false);
        assertEquals(LCOpcode.FULL_MOTOROLA_RAS_GROUP_VOICE_CHANNEL_USER, embedded.getOpcode());
        MotorolaRasGroupVoiceChannelUser flagged = assertInstanceOf(MotorolaRasGroupVoiceChannelUser.class,
                embedded);
        assertTrue(flagged.isValid());
        assertEquals(5790916, flagged.getTalkgroup().getValue());
        assertEquals(2720633, flagged.getRadio().getValue());
        assertTrue(flagged.getServiceOptions().isEncrypted());

        FullLCMessage terminator = decode(fullLc(new int[]{0x20, 0x10, 0x00, 0x58, 0x5C, 0xC4, 0x29, 0x83, 0x79},
                TERMINATOR_MASK), true);
        MotorolaRasGroupVoiceChannelUser clear = assertInstanceOf(MotorolaRasGroupVoiceChannelUser.class,
                terminator);
        assertTrue(clear.isValid());
        assertEquals(5790916, clear.getTalkgroup().getValue());
        assertEquals(2720633, clear.getRadio().getValue());
        assertFalse(clear.getServiceOptions().isEncrypted());
    }

    /**
     * Motorola FLCO 3, and FLCO 35 (RAS) with the 0x20 bit set, are unit-to-unit voice channel users with a 24-bit
     * target and source radio.
     */
    @Test
    public void motorolaUnitToUnitHas24BitIds()
    {
        FullLCMessage header = decode(fullLc(new int[]{0x03, 0x10, 0x00, 0x12, 0x34, 0x56, 0x78, 0x9A, 0xBC},
                VOICE_HEADER_MASK), false);
        assertInstanceOf(MotorolaUnitToUnitVoiceChannelUser.class, header);
        assertTrue(header.isValid());

        FullLCMessage terminator = decode(fullLc(new int[]{0x03, 0x10, 0x00, 0x12, 0x34, 0x56, 0x78, 0x9A, 0xBC},
                TERMINATOR_MASK), true);
        assertEquals(LCOpcode.FULL_MOTOROLA_UNIT_TO_UNIT_VOICE_CHANNEL_USER, terminator.getOpcode());
        MotorolaUnitToUnitVoiceChannelUser clear = assertInstanceOf(MotorolaUnitToUnitVoiceChannelUser.class,
                terminator);
        assertTrue(clear.isValid());
        assertEquals(0x123456, clear.getTargetRadio().getValue());
        assertEquals(0x789ABC, clear.getSourceRadio().getValue());
        assertFalse(clear.getServiceOptions().isEncrypted());

        FullLCMessage embedded = decode(embeddedLc(new int[]{0x23, 0x10, 0x40, 0x12, 0x34, 0x56, 0x78, 0x9A, 0xBC}),
                false);
        assertEquals(LCOpcode.FULL_MOTOROLA_RAS_UNIT_TO_UNIT_VOICE_CHANNEL_USER, embedded.getOpcode());
        MotorolaUnitToUnitVoiceChannelUser flagged = assertInstanceOf(MotorolaUnitToUnitVoiceChannelUser.class,
                embedded);
        assertTrue(flagged.isValid());
        assertEquals(0x123456, flagged.getTargetRadio().getValue());
        assertEquals(0x789ABC, flagged.getSourceRadio().getValue());
        assertTrue(flagged.getServiceOptions().isEncrypted());
    }

    /**
     * An alternate (ie RAS) embedded link control residual is learned from clean words, valid from its second sighting,
     * and then also accepted on words that BPTC corrected, while it is recent.
     */
    @Test
    public void cleanEmbeddedResidualIsLearned()
    {
        LCMessageFactory factory = new LCMessageFactory(new DMRCrcMaskManager(false));
        assertFalse(factory.createFull(embeddedLc(groupVoice(), 5, 0), 0L, 0, false).isValid(),
            "First sighting of an alternate residual should be invalid");
        assertTrue(factory.createFull(embeddedLc(groupVoice(), 5, 0), 1L, 0, false).isValid(),
            "Second clean sighting of an alternate residual should be valid");
        assertTrue(factory.createFull(embeddedLc(groupVoice(), 5, 2), 2L, 0, false).isValid(),
            "A learned residual should pass a word that BPTC corrected");
        assertFalse(factory.createFull(embeddedLc(groupVoice(), 6, 2), 3L, 0, false).isValid(),
            "Another residual should not pass a word that BPTC corrected");
        assertFalse(factory.createFull(embeddedLc(groupVoice(), 5, 2), 1L + 180_000L, 0, false).isValid(),
            "A residual not seen for over 2 minutes should not pass a word that BPTC corrected");
    }

    /**
     * Ignoring CRC checksums (ie RAS) accepts embedded link control with any residual, corrected or not.
     */
    @Test
    public void ignoreCrcAcceptsCorrectedEmbeddedLinkControl()
    {
        LCMessageFactory factory = new LCMessageFactory(new DMRCrcMaskManager(true));
        assertTrue(factory.createFull(embeddedLc(groupVoice(), 5, 0), 0L, 0, false).isValid());
        assertTrue(factory.createFull(embeddedLc(groupVoice(), 5, 2), 1L, 0, false).isValid());
    }

    /**
     * Corrupted embedded link control, whether BPTC corrected it or couldn't, doesn't teach the mask manager its
     * residual, so a repeated residual from corrupted words doesn't pass.
     */
    @Test
    public void corruptedEmbeddedResidualIsNotLearned()
    {
        LCMessageFactory factory = new LCMessageFactory(new DMRCrcMaskManager(false));
        assertFalse(factory.createFull(embeddedLc(groupVoice(), 5, 2), 0L, 0, false).isValid());
        assertFalse(factory.createFull(embeddedLc(groupVoice(), 5, BPTCBase.ERRORS_NOT_CORRECTED), 1L, 0, false).isValid());
        assertFalse(factory.createFull(embeddedLc(groupVoice(), 5, 1), 2L, 0, false).isValid(),
            "A residual seen only on corrupted words should not pass a corrected word");
        assertFalse(factory.createFull(embeddedLc(groupVoice(), 5, 0), 3L, 0, false).isValid(),
            "A residual seen only on corrupted words should not pass a clean word on its first sighting");
    }
}
