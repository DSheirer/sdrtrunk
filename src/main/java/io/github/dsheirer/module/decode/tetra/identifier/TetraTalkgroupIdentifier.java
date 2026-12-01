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

package io.github.dsheirer.module.decode.tetra.identifier;

import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.talkgroup.TalkgroupIdentifier;
import io.github.dsheirer.protocol.Protocol;

/**
 * TETRA talkgroup identifier: a 24-bit Short Subscriber Identity (SSI) used as a Group SSI (GSSI), optionally qualified
 * by the Mobile Country Code and Mobile Network Code that make up the TETRA Subscriber Identity (TSI).
 */
public class TetraTalkgroupIdentifier extends TalkgroupIdentifier
{
    private final int mMcc;
    private final int mMnc;

    /**
     * Constructs an instance
     * @param ssi short subscriber identity
     * @param mcc mobile country code, or zero if unknown
     * @param mnc mobile network code, or zero if unknown
     * @param role of the identifier
     */
    public TetraTalkgroupIdentifier(int ssi, int mcc, int mnc, Role role)
    {
        super(ssi, role);
        mMcc = mcc;
        mMnc = mnc;
    }

    public static TetraTalkgroupIdentifier createTo(int ssi)
    {
        return new TetraTalkgroupIdentifier(ssi, 0, 0, Role.TO);
    }

    public static TetraTalkgroupIdentifier createFrom(int ssi)
    {
        return new TetraTalkgroupIdentifier(ssi, 0, 0, Role.FROM);
    }

    public static TetraTalkgroupIdentifier createAny(int ssi)
    {
        return new TetraTalkgroupIdentifier(ssi, 0, 0, Role.ANY);
    }

    public int getMcc()
    {
        return mMcc;
    }

    public int getMnc()
    {
        return mMnc;
    }

    /**
     * Indicates if the identifier includes the network (MCC and MNC)
     */
    public boolean isFullyQualified()
    {
        return mMcc != 0 || mMnc != 0;
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.TETRA;
    }

    @Override
    public String toString()
    {
        if(isFullyQualified())
        {
            return mMcc + "." + mMnc + "." + getValue();
        }

        return super.toString();
    }
}
