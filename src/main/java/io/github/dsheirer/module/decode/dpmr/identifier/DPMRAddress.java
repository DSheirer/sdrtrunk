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

package io.github.dsheirer.module.decode.dpmr.identifier;

/**
 * dPMR 24-bit address utilities: the reserved gateway addresses (clause 13.4) and the user interface (dialled) form of
 * an address (Annex A, function B2).
 */
public class DPMRAddress
{
    public static final int DUMMYI = 0x000000;
    public static final int ALLTALK_FIRST = 0xF8339C;
    public static final int ALLTALK10 = 0xF833A6;
    public static final int PSTNI = 0xFFFDC0;
    public static final int PABXI = 0xFFFDC1;
    public static final int LINEI_FIRST = 0xFFFDC2;
    public static final int LINEI_LAST = 0xFFFDC5;
    public static final int IPI = 0xFFFDC6;
    public static final int COMPI = 0xFFFDC7;
    public static final int SDMI = 0xFFFDC8;
    public static final int REGI = 0xFFFDC9;
    public static final int TGI = 0xFFFDCA;
    public static final int DIVERTI = 0xFFFDCB;
    public static final int GBSI = 0xFFFDCC;
    public static final int DISPATI_FIRST = 0xFFFDCD;
    public static final int DISPATI_LAST = 0xFFFDD0;
    public static final int STUNI = 0xFFFDD1;
    public static final int RLAI = 0xFFFDD2;
    public static final int GPI = 0xFFFDD3;
    public static final int BSI_FIRST = 0xFFFDD4;
    public static final int BSI_LAST = 0xFFFDDF;
    public static final int COCHI_FIRST = 0xFFFDE0;
    public static final int COCHI_LAST = 0xFFFDEF;
    public static final int ALLI = 0xFFFDF0;
    public static final int DYNRGRP = 0xFFFDF1;
    public static final int KILLI = 0xFFFDF3;
    public static final int SERIALI_FIRST = 0xFFFE00;
    public static final int SERIALI_LAST = 0xFFFEFF;
    //Largest MS or talkgroup address (user interface 999****)
    public static final int MAXIMUM_MS_ADDRESS = 0xDF6767;
    private static final int[] B2_WEIGHTS = {1464100, 146410, 14641, 1331, 121, 11, 1};

    private DPMRAddress()
    {
        //Static utility class
    }

    /**
     * Gateway or reserved address name, or null for an MS or talkgroup address.
     * @param address 24-bit
     * @return name or null
     */
    public static String getGatewayName(int address)
    {
        if(address == DUMMYI)
        {
            return "DUMMY";
        }
        else if(address >= ALLTALK_FIRST && address < ALLTALK10)
        {
            return "ALL TALKGROUPS PREFIX " + (address - ALLTALK_FIRST);
        }
        else if(address == ALLTALK10)
        {
            return "ALL TALKGROUPS";
        }
        else if(address >= LINEI_FIRST && address <= LINEI_LAST)
        {
            return "LINE GATEWAY " + (address - LINEI_FIRST + 1);
        }
        else if(address >= DISPATI_FIRST && address <= DISPATI_LAST)
        {
            return "DISPATCHER " + (address - DISPATI_FIRST + 1);
        }
        else if(address >= BSI_FIRST && address <= BSI_LAST)
        {
            return "BASE STATION " + (address - BSI_FIRST + 1);
        }
        else if(address == COCHI_FIRST)
        {
            return "CO-CHANNEL POLL";
        }
        else if(address > COCHI_FIRST && address <= COCHI_LAST)
        {
            return "CO-CHANNEL BASE STATION " + (address - COCHI_FIRST);
        }
        else if(address == SERIALI_FIRST)
        {
            return "ESN CHECK";
        }
        else if(address > SERIALI_FIRST && address <= SERIALI_LAST)
        {
            return "ESN MANUFACTURER " + (address - SERIALI_FIRST);
        }

        return switch(address)
        {
            case PSTNI -> "PSTN GATEWAY";
            case PABXI -> "PABX GATEWAY";
            case IPI -> "IP GATEWAY";
            case COMPI -> "COMPLEMENTARY DATA";
            case SDMI -> "SHORT DATA";
            case REGI -> "REGISTRATION";
            case TGI -> "ALL TALKGROUP ADDRESSES";
            case DIVERTI -> "CALL DIVERSION";
            case GBSI -> "ALL BASE STATIONS";
            case STUNI -> "STUN/REVIVE";
            case RLAI -> "REPEAT LAST ACK";
            case GPI -> "TALKGROUP";
            case ALLI -> "ALL";
            case DYNRGRP -> "DYNAMIC REGROUP";
            case KILLI -> "KILL";
            default -> null;
        };
    }

    /**
     * Converts the 24-bit air interface address to the 7 character user interface (dialled) form using the reverse
     * of the B2 function (Annex A.1.2.1.1.6.1).  The final four characters are base 11 where 10 is the '*' wildcard
     * that identifies a talkgroup.  ie 0x1B91FD = 1234567 and 0x68BF08 = 468956*.
     * @param address 24-bit air interface address
     * @return dialled form, or null for addresses outside of the MS and talkgroup address space.
     */
    public static String toDialString(int address)
    {
        if(address <= DUMMYI || address > MAXIMUM_MS_ADDRESS)
        {
            return null;
        }

        StringBuilder sb = new StringBuilder();
        int remainder = address;

        for(int weight : B2_WEIGHTS)
        {
            int digit = remainder / weight;
            remainder %= weight;
            sb.append(digit == 10 ? '*' : (char)('0' + digit));
        }

        return sb.toString();
    }

    /**
     * Formats the address for display: decimal value with the gateway name or the dialled form.
     */
    public static String format(int address)
    {
        String gateway = getGatewayName(address);

        if(gateway != null)
        {
            return address + "[" + gateway + "]";
        }

        String dial = toDialString(address);
        return dial != null ? address + "(" + dial + ")" : String.valueOf(address);
    }
}
