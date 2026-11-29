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

package io.github.dsheirer.module.decode.tetra.message.dmo;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * Creates DMO messages from the message type value
 */
public class DmMessageFactory
{
    public static final int DM_RESERVED = 0;
    public static final int DM_SETUP = 8;
    public static final int DM_SETUP_PRESENCE = 9;
    public static final int DM_CONNECT = 10;
    public static final int DM_CONNECT_ACKNOWLEDGE = 12;
    public static final int DM_OCCUPIED = 13;
    public static final int DM_RELEASE = 14;
    public static final int DM_TX_CEASED = 15;

    private DmMessageFactory()
    {
    }

    /**
     * Creates the DMO message
     * @param message starting at the message dependent elements
     * @param context of reception
     * @param addressing from the MAC header
     */
    public static DmMessage create(CorrectedBinaryMessage message, TetraContext context, DmAddressing addressing)
    {
        return switch(addressing.messageType())
        {
            case DM_RESERVED -> new DmReserved(message, context, addressing);
            case 1 -> new DmSdsOccupied(message, context, addressing);
            case 2 -> new DmTimingRequest(message, context, addressing);
            case 3 -> new DmTimingAcknowledge(message, context, addressing);
            case DM_SETUP -> new DmSetup(message, context, addressing);
            case DM_SETUP_PRESENCE -> new DmSetupPresence(message, context, addressing);
            case DM_CONNECT -> new DmConnect(message, context, addressing);
            case 11 -> new DmDisconnect(message, context, addressing);
            case DM_CONNECT_ACKNOWLEDGE -> new DmConnectAcknowledge(message, context, addressing);
            case DM_OCCUPIED -> new DmOccupied(message, context, addressing);
            case DM_RELEASE -> new DmRelease(message, context, addressing);
            case DM_TX_CEASED -> new DmTxCeased(message, context, addressing);
            case 16 -> new DmTxRequest(message, context, addressing);
            case 17 -> new DmTxAccept(message, context, addressing);
            case 18 -> new DmPreempt(message, context, addressing);
            case 19 -> new DmPreAccept(message, context, addressing);
            case 20 -> new DmReject(message, context, addressing);
            case 21 -> new DmInfo(message, context, addressing);
            case 22 -> new DmSdsUnitData(message, context, addressing);
            case 23 -> new DmSdsData(message, context, addressing);
            case 24 -> new DmSdsAcknowledge(message, context, addressing);
            default -> new DmGatewayOrProprietary(message, context, addressing);
        };
    }
}
