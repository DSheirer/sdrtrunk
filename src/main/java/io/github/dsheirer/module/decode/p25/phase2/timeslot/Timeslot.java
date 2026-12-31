/*
 * *****************************************************************************
 * Copyright (C) 2014-2024 Dennis Sheirer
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

package io.github.dsheirer.module.decode.p25.phase2.timeslot;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.FragmentedIntField;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.DataUnitID;
import io.github.dsheirer.module.decode.p25.phase2.message.P25P2Message;

/**
 * Base timeslot class.
 */
public abstract class Timeslot extends P25P2Message
{
    private static final FragmentedIntField DATA_UNIT_ID = FragmentedIntField.of(0,1,74,75,244,245,318,319);
    private static final int[] DUID_DIBITS = {0, 37, 122, 159};
    private DataUnitID mDataUnitID;

    /**
     * Constructs a scrambled timeslot instance and automatically descrambles the transmitted bits.
     * @param message containing transmitted bits and bit error count
     * @param dataUnitID that identifies this timeslot
     * @param scramblingSequence to descramble this timeslot
     * @param timeslot or timeslot 0 or 1
     * @param timestamp the message was received
     */
    protected Timeslot(CorrectedBinaryMessage message, DataUnitID dataUnitID, BinaryMessage scramblingSequence,
                       int timeslot, long timestamp)
    {
        this(message, dataUnitID, timeslot, timestamp);
        getMessage().xor(scramblingSequence);
    }

    /**
     * Constructs an unscrambled timeslot instance.
     * @param message containing transmitted bits and bit error count
     * @param dataUnitID that identifies this timeslot
     * @param timeslot or timeslot 0 or 1
     * @param timestamp the message was received
     */
    protected Timeslot(CorrectedBinaryMessage message, DataUnitID dataUnitID, int timeslot, long timestamp)
    {
        super(message, 0, timeslot, timestamp);
        mDataUnitID = dataUnitID;
    }

    public DataUnitID getDataUnitID()
    {
        return mDataUnitID;
    }

    /**
     * Lookup the Data Unit ID for this timeslot
     * @param message containing a 320-bit timeslot frame with interleaved 8-bit duid value.
     * @return data unit id or the id with the closest hamming distance to the decoded value.
     */
    public static DataUnitID getDuid(CorrectedBinaryMessage message)
    {
        return getDuid(message, null);
    }

    /**
     * Lookup the Data Unit ID for this timeslot, using the soft symbols to choose between codewords that are equally
     * close to a value with two bit errors.
     * @param message containing a 320-bit timeslot frame with interleaved 8-bit duid value.
     * @param softSymbols (radians) for each of the 160 dibits in the timeslot, or null
     * @return data unit id, or UNKNOWN when the value can't be decoded.
     */
    public static DataUnitID getDuid(CorrectedBinaryMessage message, float[] softSymbols)
    {
        return DataUnitID.fromEncodedValue(message.getInt(DATA_UNIT_ID), getDuidBitReliabilities(softSymbols));
    }

    /**
     * Indicates if the timeslot bit is one of the 8 DUID bits.
     * @param index of the bit in the timeslot, 0-319
     */
    protected static boolean isDuidBit(int index)
    {
        for(int duidIndex: DATA_UNIT_ID.indices())
        {
            if(duidIndex == index)
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Reliabilities of the 8 DUID bits, most significant first: the distance (radians) of each soft symbol from that
     * bit's decision boundary.  The first bit of a dibit is set for a negative phase (boundary at 0 and +/- PI) and the
     * second bit for a phase beyond +/- PI/2.
     * @param softSymbols for the 160 dibits in the timeslot, or null
     * @return reliabilities or null
     */
    private static float[] getDuidBitReliabilities(float[] softSymbols)
    {
        if(softSymbols == null || softSymbols.length < 160)
        {
            return null;
        }

        float[] reliabilities = new float[8];

        for(int x = 0; x < 4; x++)
        {
            float symbol = softSymbols[DUID_DIBITS[x]];
            reliabilities[x * 2] = getBitReliability(symbol, true);
            reliabilities[x * 2 + 1] = getBitReliability(symbol, false);
        }

        return reliabilities;
    }

    /**
     * Reliability of one bit of a dibit: the distance (radians) of the soft symbol from that bit's decision boundary.
     * @param symbol phase (radians)
     * @param firstBit true for the first bit of the dibit, or false for the second bit.
     * @return reliability
     */
    protected static float getBitReliability(float symbol, boolean firstBit)
    {
        symbol -= (float)(2.0 * Math.PI) * Math.round(symbol / (float)(2.0 * Math.PI));
        float magnitude = Math.abs(symbol);
        return firstBit ? Math.min(magnitude, (float)Math.PI - magnitude) :
                Math.abs(magnitude - (float)(Math.PI / 2.0));
    }

    public String toString()
    {
        return getDataUnitID().toString();
    }
}
