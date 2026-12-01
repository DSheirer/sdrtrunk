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

package io.github.dsheirer.module.decode.tetra.message.type;

/**
 * Basic service information element (8 bits): circuit mode type, encryption flag, communication type and either the
 * speech service or the slots per frame (EN 300 392-2 clause 14.8.2)
 */
public record BasicServiceInformation(int value)
{
    public CircuitModeType getCircuitModeType()
    {
        return CircuitModeType.fromValue((value >> 5) & 0x7);
    }

    public boolean isEndToEndEncrypted()
    {
        return ((value >> 4) & 0x1) == 1;
    }

    public CommunicationType getCommunicationType()
    {
        return CommunicationType.fromValue((value >> 2) & 0x3);
    }

    public boolean isSpeech()
    {
        return getCircuitModeType() == CircuitModeType.SPEECH_TCH_S;
    }

    /**
     * Indicates if the communication is addressed to a group
     */
    public boolean isGroupCall()
    {
        return getCommunicationType() != CommunicationType.POINT_TO_POINT;
    }

    /**
     * Speech service (speech circuit mode) or the number of slots per frame minus one (data)
     */
    public int getServiceValue()
    {
        return value & 0x3;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();
        sb.append(getCircuitModeType()).append(' ').append(getCommunicationType());

        if(isEndToEndEncrypted())
        {
            sb.append(" E2E ENCRYPTED");
        }

        if(!isSpeech())
        {
            sb.append(" SLOTS:").append(getServiceValue() + 1);
        }

        return sb.toString();
    }
}
