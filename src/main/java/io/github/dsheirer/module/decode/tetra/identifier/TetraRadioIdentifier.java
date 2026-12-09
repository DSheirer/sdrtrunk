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
import io.github.dsheirer.identifier.radio.RadioIdentifier;
import io.github.dsheirer.protocol.Protocol;

/**
 * TETRA radio identifier: a 24-bit Short Subscriber Identity (SSI) used as an Individual SSI (ISSI), optionally qualified
 * by the Mobile Country Code and Mobile Network Code that make up the TETRA Subscriber Identity (TSI).
 */
public class TetraRadioIdentifier extends RadioIdentifier
{
    private final int mMcc;
    private final int mMnc;
    //DMO pseudo SSI that the radio used as its layer 2 address in the call, or zero
    private final int mPseudoSsi;

    /**
     * Constructs an instance
     * @param ssi short subscriber identity
     * @param mcc mobile country code, or zero if unknown
     * @param mnc mobile network code, or zero if unknown
     * @param role of the identifier
     */
    public TetraRadioIdentifier(int ssi, int mcc, int mnc, Role role)
    {
        this(ssi, mcc, mnc, role, 0);
    }

    /**
     * Constructs a true identity that also carries the DMO pseudo SSI the radio used as its layer 2 address.  The
     * pseudo SSI is informational: equality and aliasing use the true identity only.
     * @param pseudoSsi pseudo SSI, or zero
     */
    public TetraRadioIdentifier(int ssi, int mcc, int mnc, Role role, int pseudoSsi)
    {
        super(ssi, role);
        mMcc = mcc;
        mMnc = mnc;
        mPseudoSsi = pseudoSsi;
    }

    /**
     * DMO pseudo SSI that the radio used as its layer 2 address, or zero
     */
    public int getPseudoSsi()
    {
        return mPseudoSsi;
    }

    public boolean hasPseudoSsi()
    {
        return mPseudoSsi > 0;
    }

    public static TetraRadioIdentifier createTo(int ssi)
    {
        return new TetraRadioIdentifier(ssi, 0, 0, Role.TO);
    }

    public static TetraRadioIdentifier createFrom(int ssi)
    {
        return new TetraRadioIdentifier(ssi, 0, 0, Role.FROM);
    }

    public static TetraRadioIdentifier createAny(int ssi)
    {
        return new TetraRadioIdentifier(ssi, 0, 0, Role.ANY);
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
        String identity = isFullyQualified() ? mMcc + "." + mMnc + "." + getValue() : super.toString();
        return hasPseudoSsi() ? identity + "/P" + mPseudoSsi : identity;
    }
}
