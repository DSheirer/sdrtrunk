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

package io.github.dsheirer.module.decode.p25.hvd;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.edac.ReedSolomonErasureDecoder;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.p25.identifier.APCO25Nac;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.RfssStatusBroadcastImplicit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Error corrected content of one HVD slot. The format was derived from recordings and isn't from a specification.
 *
 * The 276-bit slot is three groups of a 2-bit field followed by 90 bits. The 2-bit fields aren't part of the codeword,
 * have always been zero, and their purpose isn't known. The three groups of 90 bits are a codeword of 33 message and 12
 * parity symbols from the same RS(63,35,29) code as P25 Phase 2: the first 2 message symbols are shortened and the last
 * 16 parity symbols are punctured. The slot isn't scrambled or interleaved.
 *
 * The 198 message bits are a 22 octet payload in the style of a Phase 2 MAC message, a 12-bit NAC, and 10 bits with an
 * unknown purpose. No checksum has been identified.
 */
public class HvdPayload
{
    private static final ReedSolomonErasureDecoder REED_SOLOMON = ReedSolomonErasureDecoder.p25_63_35_29();
    private static final int SLOT_BITS = 276;
    private static final int GROUP_BITS = 92;
    private static final int GROUP_FIELD_BITS = 2;
    private static final int SYMBOL_BITS = 6;
    private static final int MESSAGE_SYMBOLS = 33;
    private static final int PUNCTURED = 16;
    /** Codeword index of the first transmitted message symbol. The 2 indices above this are shortened. */
    private static final int FIRST_INDEX = 60;
    /**
     * The code can correct 6 symbols, but then accepts 1 in 10,000 random slots, and there is no checksum to reject
     * them. The limit of 5 reduces that to fewer than 1 in a million.
     */
    static final int MAX_CORRECTED_SYMBOLS = 5;
    private static final int PAYLOAD_BITS = 176;
    private static final IntField OPCODE = IntField.length8(0);
    private static final IntField NAC = IntField.length12(PAYLOAD_BITS);
    private static final int UNKNOWN_START = PAYLOAD_BITS + 12;
    private static final int OPCODE_RFSS_STATUS_BROADCAST = 0x7A;

    private final CorrectedBinaryMessage mMessage;
    private final Identifier mNAC;
    private final RfssStatusBroadcastImplicit mRfssStatus;

    private HvdPayload(CorrectedBinaryMessage message)
    {
        mMessage = message;
        mNAC = APCO25Nac.create(message.getInt(NAC));
        mRfssStatus = message.getInt(OPCODE) == OPCODE_RFSS_STATUS_BROADCAST ?
            new RfssStatusBroadcastImplicit(message, 0) : null;
    }

    /**
     * Decodes a slot
     * @param hex of the 276 slot bits
     * @return payload or null if the slot has too many errors
     */
    static HvdPayload decode(String hex)
    {
        int[] codeword = new int[63];
        int index = 0;

        for(int bit = 0; bit < SLOT_BITS; bit++)
        {
            if(bit % GROUP_BITS >= GROUP_FIELD_BITS)
            {
                int value = Character.digit(hex.charAt(bit / 4), 16) >> (3 - bit % 4) & 1;
                int symbol = FIRST_INDEX - index++ / SYMBOL_BITS;
                codeword[symbol] = codeword[symbol] << 1 | value;
            }
        }

        int[] erasures = new int[REED_SOLOMON.getParityCount()];

        for(int x = 0; x < PUNCTURED; x++)
        {
            erasures[x] = x;
        }

        int[] corrected = new int[63];

        if(REED_SOLOMON.decode(codeword, corrected, erasures, PUNCTURED))
        {
            return null;
        }

        int symbols = 0;
        int bits = 0;

        for(int x = PUNCTURED; x < corrected.length; x++)
        {
            if(corrected[x] != codeword[x])
            {
                symbols++;
                bits += Integer.bitCount(corrected[x] ^ codeword[x]);
            }
        }

        //The shortened symbols are known to be zero, so a correction there is a decoding failure
        if(symbols > MAX_CORRECTED_SYMBOLS || corrected[61] != 0 || corrected[62] != 0)
        {
            return null;
        }

        CorrectedBinaryMessage message = new CorrectedBinaryMessage(MESSAGE_SYMBOLS * SYMBOL_BITS);

        for(int x = 0; x < MESSAGE_SYMBOLS; x++)
        {
            message.load(x * SYMBOL_BITS, SYMBOL_BITS, corrected[FIRST_INDEX - x]);
        }

        message.setCorrectedBitCount(bits);
        return new HvdPayload(message);
    }

    /** The 22 octet payload */
    public String getHex()
    {
        StringBuilder sb = new StringBuilder();

        for(int x = 0; x < PAYLOAD_BITS; x += 8)
        {
            sb.append(String.format("%02X", mMessage.getInt(x, x + 7)));
        }

        return sb.toString();
    }

    public Identifier getNAC()
    {
        return mNAC;
    }

    /** Ten bits following the NAC, with an unknown purpose. The idle message has 0010000000. */
    public String getUnknownBits()
    {
        StringBuilder sb = new StringBuilder();

        for(int x = UNKNOWN_START; x < mMessage.size(); x++)
        {
            sb.append(mMessage.get(x) ? '1' : '0');
        }

        return sb.toString();
    }

    /** Status of the site, that is sent when the channel is idle, or null if this is a different message. */
    public RfssStatusBroadcastImplicit getRfssStatus()
    {
        return mRfssStatus;
    }

    /** Count of bits that were corrected */
    public int getCorrectedBitCount()
    {
        return mMessage.getCorrectedBitCount();
    }

    public List<Identifier> getIdentifiers()
    {
        List<Identifier> identifiers = new ArrayList<>();
        identifiers.add(mNAC);

        if(mRfssStatus != null)
        {
            identifiers.addAll(mRfssStatus.getIdentifiers());
        }

        return Collections.unmodifiableList(identifiers);
    }

    @Override
    public String toString()
    {
        return "NAC:" + mNAC + (mRfssStatus != null ? " " + mRfssStatus : " UNKNOWN MESSAGE") + " MSG:" + getHex() +
            " UNKNOWN BITS:" + getUnknownBits();
    }
}
