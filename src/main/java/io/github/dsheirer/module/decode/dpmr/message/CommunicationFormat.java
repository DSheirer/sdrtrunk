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

package io.github.dsheirer.module.decode.dpmr.message;

/**
 * Communications format (F) field (clause 5.5.6): the source of the message.  Mode 1 systems use values 0 (all call)
 * and 1 (peer to peer); Mode 2 and Mode 3 systems use all four values to identify the uplink and downlink.  The labels
 * cover both interpretations.
 */
public enum CommunicationFormat
{
    ALL_CALL("ALL CALL/BROADCAST DOWNLINK"),
    PEER_TO_PEER("PEER-TO-PEER/BROADCAST UPLINK"),
    UPLINK("BS UPLINK"),
    DOWNLINK("BS DOWNLINK");

    private final String mLabel;

    CommunicationFormat(String label)
    {
        mLabel = label;
    }

    /**
     * Lookup the format from the 2-bit field value.
     */
    public static CommunicationFormat fromValue(int value)
    {
        return values()[value & 0x3];
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
