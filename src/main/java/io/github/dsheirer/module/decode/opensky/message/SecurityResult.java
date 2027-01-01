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
package io.github.dsheirer.module.decode.opensky.message;

/**
 * Candidate meanings of the result of a key exchange (see SecurityMessage), which haven't been observed in recordings.
 * The names use the CDPD terms: MDIS is the network, MES is the radio, and PKSN is a public key sequence number.
 */
public enum SecurityResult
{
    AUTHENTIC(0),
    UNSPECIFIED_FAILURE(1),
    BAD_MDIS_PKSN(2),
    BAD_MES_PKSN(3),
    UNKNOWN_MES(4),
    AUTHENTICATION_FAILURE(5),
    UNKNOWN_DOMAIN(6),
    KEY_SYNC_BIT_MISMATCH(7),
    ALGORITHM_NOT_SUPPORTED(8),
    KEY_SIZE_NOT_SUPPORTED(9),
    METHOD_NOT_SUPPORTED(10),
    ALGORITHM_AND_METHOD_NOT_SUPPORTED(11),
    MDIS_BUSY(12),

    UNKNOWN(-1);

    private final int mCode;

    SecurityResult(int code)
    {
        mCode = code;
    }

    /** Value of the result, or -1 for UNKNOWN */
    public int getCode()
    {
        return mCode;
    }

    /**
     * Finds a result
     * @param value of the result
     * @return result, or UNKNOWN
     */
    public static SecurityResult fromValue(int value)
    {
        for(SecurityResult result : values())
        {
            if(result.mCode == value)
            {
                return result;
            }
        }

        return UNKNOWN;
    }
}
