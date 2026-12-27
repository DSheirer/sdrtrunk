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

package io.github.dsheirer.module.decode.tetrapol.message.tsdu;

import io.github.dsheirer.module.decode.tetrapol.message.tsdu.TsduLayout.Format;
import java.util.EnumMap;
import java.util.Map;

/**
 * Field layouts of the TSDUs that are decoded generically, from the information elements lists of PAS 0001-3-2 4.4
 * (version 2.3.9).  The layouts start after the CODOP: the transport layer has removed the application references
 * and connection priority of the TSDUs that are conveyed in a connection request (CR) TPDU.  TSDUs whose structure is
 * defined in other parts of the specification (PAS 0001-13-2 data messages and PAS 0001-16-1 terminal management) show
 * their content as data.
 */
public final class TsduLayouts
{
    private static final Map<TsduType,TsduLayout> LAYOUTS = new EnumMap<>(TsduType.class);
    private static final String CHANNEL = "CHANNEL";
    private static final String CALL_PRIORITY = "CALL PRIORITY";
    private static final String CAUSE = "CAUSE";
    private static final String CELL = "CELL";
    private static final String COVERAGE = "COVERAGE";
    private static final String GROUP = "GROUP";
    private static final String KEY = "KEY";
    private static final String OG_NB = "OG NB";

    static
    {
        //Common and transport protocol management
        empty(TsduType.D_END);
        put(TsduType.D_BACK_CCH, TsduLayout.builder().field(CAUSE, 8, Format.CAUSE).address("CALLED"));
        cause(TsduType.U_ABORT);
        cause(TsduType.U_TERMINATE);
        cause(TsduType.U_EVENT_REPORT);
        cause(TsduType.U_ERROR_REPORT);
        put(TsduType.D_CALL_WAITING, TsduLayout.builder().field(CALL_PRIORITY, 4).field("APPLI SAP", 4)
            .field("CALL ID", 8).optional());
        put(TsduType.D_AUTHENTICATION, TsduLayout.builder().field(KEY, 8, Format.KEY_REFERENCE)
            .field("VALID RT", 64, Format.HEX));
        put(TsduType.U_AUTHENTICATION, resultRt());
        put(TsduType.D_AUTHORISATION, TsduLayout.builder().optional());
        put(TsduType.D_CHANNEL_INIT, TsduLayout.builder().field("ORGANISATION", 8, Format.HEX).field(CHANNEL, 12));

        //Registration
        put(TsduType.U_REGISTRATION_REQ, TsduLayout.builder().address("HOST").field("SYSTEM ID", 8, Format.HEX)
            .field("SERIAL", 32, Format.HEX).field("REG SEQ", 16).field("COMPLETE REG", 8)
            .field("RT STATUS", 8, Format.HEX));
        put(TsduType.D_FORCED_REGISTRATION, TsduLayout.builder().address("CALLING"));
        put(TsduType.U_LOCATION_ACTIVITY, TsduLayout.builder().field("RT STATUS", 8, Format.HEX));
        put(TsduType.U_PERIODIC_ACCESS_SUBSCRIPTION_RQ, TsduLayout.builder().field("SUB APPLI", 4)
            .field("SUBSCRIPTION INFO", 4, Format.HEX).field("ACCESS PROFILE", 4).field("ACCESS CLASS", 4)
            .field("DATA LENGTH", 8));
        put(TsduType.D_PERIODIC_ACCESS_SUBSCRIPTION_ACK, TsduLayout.builder().field("SUB APPLI", 4)
            .field("SUBSCRIPTION INFO", 4, Format.HEX).field(CAUSE, 8, Format.CAUSE).field("DDCH NUMBER", 4)
            .field("ACCESS PROFILE", 4).field("FIRST RADIO SLOT", 16));
        put(TsduType.D_PERIODIC_ACCESS_SUBSCRIPTION_NACK, TsduLayout.builder().field("SUB APPLI", 4)
            .field(CAUSE, 8, Format.CAUSE));

        //Private voice call
        put(TsduType.U_CALL_SETUP, TsduLayout.builder().addressList("CALLED").optional());
        empty(TsduType.D_CALL_ALERT);
        empty(TsduType.U_CALL_ANSWER);
        put(TsduType.D_CALL_SWITCH, TsduLayout.builder().field("CALL TYPE", 8, Format.HEX).field(CHANNEL, 12)
            .field("SCR UP", 8).field("SCR DOWN", 8).field(KEY, 8, Format.KEY_REFERENCE)
            .field("VALID RT", 64, Format.HEX).address("CALLING").conditional("KEY OF CALL", 128, Format.HEX)
            .optional());
        put(TsduType.U_CALL_INTRUSION_PC, TsduLayout.builder().address("CALLING"));
        put(TsduType.U_CALL_INTRUSION_OCH, TsduLayout.builder().field(COVERAGE, 8));
        put(TsduType.U_CALL_INTRUSION_ECH, TsduLayout.builder().field(CELL, 12, Format.CELL_ID));
        put(TsduType.D_TRANSFER_NAK, TsduLayout.builder().field(CAUSE, 8, Format.CAUSE)
            .conditionalAddress("TRANSFER"));
        put(TsduType.U_TRANSFER_REQ, TsduLayout.builder().addressList("TRANSFER"));
        put(TsduType.U_CALL_RELEASE, TsduLayout.builder().address("CALLING"));
        put(TsduType.U_CALL_CONNECT, resultRt());
        put(TsduType.D_CALL_START, TsduLayout.builder().optional());
        data(TsduType.D_CALL_ACTIVATION);
        data(TsduType.D_CALL_COMPOSITION);
        data(TsduType.D_CALL_END);
        data(TsduType.D_CALL_OVERLOAD_ID);

        //Data
        put(TsduType.D_FUNCTIONAL_SHORT_DATA, TsduLayout.builder().field("SHORT DATA", 64, Format.HEX));
        put(TsduType.D_EXPLICIT_SHORT_DATA, TsduLayout.builder().field("SHORT DATA", 64, Format.HEX));
        put(TsduType.U_DATA_DOWN_ACCEPT, resultRt());
        data(TsduType.U_DATA_MSG_UP);
        data(TsduType.D_DATA_MSG_DOWN);
        put(TsduType.D_BROADCAST, TsduLayout.builder().field(CALL_PRIORITY, 4).field("MESSAGE REF", 16)
            .field(KEY, 8, Format.KEY_REFERENCE).data("DATA"));
        data(TsduType.D_DATA_SERV);
        put(TsduType.D_DATA_DOWN_STATUS, TsduLayout.builder().field("RT STATUS CODE", 8, Format.HEX)
            .field("RT STATUS INFO", 8, Format.HEX).field(CELL, 12, Format.CELL_ID).field("RT", 36, Format.BCD));
        empty(TsduType.D_CONNECT_CCH);
        put(TsduType.D_DATA_AUTHENTICATION, TsduLayout.builder().field("AUTHENTICATION KEY", 8,
            Format.KEY_REFERENCE).field("VALID RT", 64, Format.HEX).field("CIPHER KEY", 8, Format.KEY_REFERENCE));
        put(TsduType.D_DATA_REQUEST, TsduLayout.builder().field("AUTHENTICATION KEY", 8, Format.KEY_REFERENCE)
            .field("VALID RT", 64, Format.HEX).field("CIPHER KEY", 8, Format.KEY_REFERENCE)
            .field("TRANS MODE", 4).field("TRANS PARAM1", 16, Format.HEX).field("TRANS PARAM2", 16, Format.HEX)
            .conditional("TRANS PARAM3", 16, Format.HEX));
        empty(TsduType.D_DCH_OPEN);
        put(TsduType.U_DATA_REQUEST, TsduLayout.builder().field("TRANS MODE", 4).field("TRANS PARAM1", 16, Format.HEX)
            .field("TRANS PARAM2", 16, Format.HEX));
        put(TsduType.D_EXTENDED_STATUS, TsduLayout.builder().field("RT STATUS CODE", 8, Format.HEX)
            .field("RT STATUS INFO", 8, Format.HEX).address("CALLING").field(CALL_PRIORITY, 4).address("CALLED"));
        empty(TsduType.D_CCH_OPEN);
        put(TsduType.D_BROADCAST_WAITING, TsduLayout.builder().field("BROADCAST REF", 16, Format.HEX)
            .field("TRANS PARAM3", 16, Format.HEX));

        //Group communication and emergency open channel
        put(TsduType.U_OCH_RELEASE, TsduLayout.builder().field(COVERAGE, 8));
        put(TsduType.U_OCH_SETUP, TsduLayout.builder().field(COVERAGE, 8).field(KEY, 8, Format.KEY_REFERENCE)
            .field(OG_NB, 4).repeat(OG_NB, GROUP, 12, Format.DECIMAL));
        put(TsduType.U_ECH_CLOSE, TsduLayout.builder().field(CELL, 12, Format.CELL_ID));
        put(TsduType.U_ECH_SETUP, TsduLayout.builder().address("CALLING").field(KEY, 8, Format.KEY_REFERENCE)
            .field(CELL, 12, Format.CELL_ID));
        put(TsduType.D_ECH_ACTIVATION, TsduLayout.builder().field("ACTIVATION", 4, Format.ACTIVATION_MODE)
            .field(GROUP, 12).field(CELL, 12, Format.CELL_ID).field(CHANNEL, 12).field("SCR UP", 8)
            .field("SCR DOWN", 8).field(KEY, 8, Format.KEY_REFERENCE).optional());
        put(TsduType.D_ECH_REJECT, TsduLayout.builder().field("ACTIVATION", 4, Format.ACTIVATION_MODE)
            .field(GROUP, 12).field(CELL, 12, Format.CELL_ID).field(CAUSE, 8, Format.CAUSE)
            .field("HOME CELL", 12, Format.CELL_ID));
        empty(TsduType.D_EMERGENCY_ACK);
        cause(TsduType.D_EMERGENCY_NAK);
        put(TsduType.U_EMERGENCY_REQ, TsduLayout.builder().address("CALLING").optional());
        put(TsduType.D_GROUP_OVERLOAD_ID, TsduLayout.builder().field("ACTIVATION", 4, Format.ACTIVATION_MODE)
            .field(GROUP, 12).field(COVERAGE, 8).field("ORGANISATION", 8, Format.HEX));
        empty(TsduType.D_PRIORITY_GRP_WAITING);
        put(TsduType.D_OC_ACTIVATION, TsduLayout.builder().field("OC MODE", 1).field("OBJECT", 27).field(CHANNEL, 12)
            .field("SCR UP", 8).field("SCR DOWN", 8).field(KEY, 8, Format.KEY_REFERENCE).optional());
        put(TsduType.D_OC_REJECT, TsduLayout.builder().field("OC MODE", 1).field("OBJECT", 27)
            .field(CAUSE, 8, Format.CAUSE));
        put(TsduType.D_OC_PAGING, TsduLayout.builder().field("OC MODE", 1).field("OBJECT", 27)
            .field(KEY, 8, Format.KEY_REFERENCE));

        put(TsduType.D_INFORMATION_DELIVERY, TsduLayout.builder().informationList());

        //Status management
        empty(TsduType.D_ACCESS_DISABLED);
        empty(TsduType.D_TRAFFIC_ENABLED);
        empty(TsduType.D_TRAFFIC_DISABLED);
        empty(TsduType.U_DEVIATION_CLEAR);
        put(TsduType.U_DEVIATION_SET, TsduLayout.builder().address("FORWARD"));
        put(TsduType.D_DEVIATION_ON, TsduLayout.builder().address("FORWARD"));
        data(TsduType.D_ABILITY_MNGT);
        empty(TsduType.D_SERVICE_DISABLED);

        //Broadcast
        put(TsduType.D_ECCH_DESCRIPTION, TsduLayout.builder().field("ECCH ORGANISATION", 8, Format.HEX)
            .field(CHANNEL, 12).field("SCR UP", 8).field("SCR DOWN", 8));
    }

    private TsduLayouts()
    {
    }

    /**
     * Layout of the TSDU type, or null when the type is not decoded generically.
     */
    public static TsduLayout get(TsduType type)
    {
        return LAYOUTS.get(type);
    }

    private static void put(TsduType type, TsduLayout.Builder builder)
    {
        LAYOUTS.put(type, builder.build());
    }

    private static void empty(TsduType type)
    {
        put(type, TsduLayout.builder());
    }

    private static void data(TsduType type)
    {
        put(type, TsduLayout.builder().data("DATA"));
    }

    private static void cause(TsduType type)
    {
        put(type, TsduLayout.builder().field(CAUSE, 8, Format.CAUSE));
    }

    /**
     * VAL and RESULT_RT of the authentication answers
     */
    private static TsduLayout.Builder resultRt()
    {
        return TsduLayout.builder().field("VAL", 8).field("RESULT RT", 32, Format.HEX);
    }
}
