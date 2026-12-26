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

package io.github.dsheirer.module.decode.moto.message;

/**
 * Base network or system status update.  One word, with a 3-bit opcode and 13 bits of data in the address.  Opcode 1
 * carries the connect tone of the system.
 */
public abstract class StatusUpdate extends MotorolaTypeIIMessage
{
    private static final int OPCODE_SHIFT = 13;
    private static final int DATA_MASK = 0x1FFF;
    private static final int OPCODE_SYSTEM_PARAMETERS = 1;
    private static final int CONNECT_TONE_MASK = 0xE0;
    private static final int CONNECT_TONE_SHIFT = 5;
    private static final double[] CONNECT_TONES = {105.88, 76.60, 83.72, 90.00, 97.30, 116.13, 128.57, 138.46};

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param word with the status
     */
    protected StatusUpdate(long timestamp, OutboundSignallingWord word)
    {
        super(timestamp, word);
    }

    /**
     * Opcode that identifies the content of the data
     */
    public int getOpcode()
    {
        return getWord(0).getAddress() >> OPCODE_SHIFT;
    }

    /**
     * Data for the opcode
     */
    public int getData()
    {
        return getWord(0).getAddress() & DATA_MASK;
    }

    /**
     * Indicates if this status update carries the connect tone.
     */
    public boolean hasConnectTone()
    {
        return getOpcode() == OPCODE_SYSTEM_PARAMETERS;
    }

    /**
     * Connect tone, in Hertz, that a radio sends with analog voice.  Valid when hasConnectTone() is true.
     */
    public double getConnectTone()
    {
        return CONNECT_TONES[(getData() & CONNECT_TONE_MASK) >> CONNECT_TONE_SHIFT];
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" OPCODE:").append(getOpcode());
        sb.append(" DATA:").append(String.format("%04X", getData()));

        if(hasConnectTone())
        {
            sb.append(" CONNECT TONE:").append(getConnectTone());
        }

        return sb.toString();
    }
}
