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

package io.github.dsheirer.module.decode.dmr.message.data.csbk;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.standard.ahoy.StunReviveKill;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.standard.announcement.LocalTime;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.standard.announcement.MassRegistration;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.TimeZone;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Field layouts of the C_BCAST Local_Time and MassReg CSBKs and the C_AHOY stun/revive CSBK, from
 * ETSI TS 102 361-4 V1.12.1 table 7.20 (C_BCAST), tables 7.73/7.74 (Local_Time), table 7.76 (MassReg) and
 * tables 7.22/7.50 and 6.19 (C_AHOY stun/revive).
 */
public class CSBKBroadcastAndAhoyFieldTest
{
    private static final int OPCODE_AHOY = 0x1C;
    private static final int OPCODE_ANNOUNCEMENT = 0x28;
    private static final int ANNOUNCEMENT_LOCAL_TIME = 3;
    private static final int ANNOUNCEMENT_MASS_REGISTRATION = 4;
    private static final int SERVICE_KIND_SUPPLEMENTARY = 0xD;
    private static final int STUNI = 0xFFFECC;

    /**
     * Creates a single block CSBK: LB = 1, PF = 0, opcode, FID = 0 (standard).
     */
    private static CorrectedBinaryMessage csbk(int opcode)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(96);
        message.set(0);
        message.load(2, 6, opcode);
        message.load(8, 8, 0);
        return message;
    }

    /**
     * Creates a C_BCAST (table 7.20) with the announcement type, broadcast parameters 1 (14 bits) and 2 (24 bits).
     */
    private static CSBKMessage announcement(int type, int parms1, int parms2)
    {
        CorrectedBinaryMessage message = csbk(OPCODE_ANNOUNCEMENT);
        message.load(16, 5, type);
        message.load(21, 14, parms1);
        message.load(35, 1, 0);      //Reg
        message.load(36, 4, 0);      //Backoff
        message.load(40, 16, 0x1234); //System Identity Code
        message.load(56, 24, parms2);
        return CSBKMessageFactory.create(null, message, null, null, 0L, 1);
    }

    /**
     * Broadcast parameters 1 of Local_Time (table 7.73): B_DAY 5, B_MONTH 4, UTC_OFFSET 4, UTC_OFFSET_SIGN 1.
     */
    private static int localTimeParms1(int day, int month, int utcOffset, boolean negative)
    {
        return (day << 9) | (month << 5) | (utcOffset << 1) | (negative ? 1 : 0);
    }

    /**
     * Broadcast parameters 2 of Local_Time (table 7.73): B_HOURS 5, B_MINS 6, B_SECS 6, DAYOF_WEEK 3,
     * UTC_OFFSET_FRACTION 2, reserved 2.
     */
    private static int localTimeParms2(int hours, int minutes, int seconds, int dayOfWeek, int fraction)
    {
        return (hours << 19) | (minutes << 13) | (seconds << 7) | (dayOfWeek << 4) | (fraction << 2);
    }

    private static LocalTime localTime(int parms1, int parms2)
    {
        return assertInstanceOf(LocalTime.class, announcement(ANNOUNCEMENT_LOCAL_TIME, parms1, parms2));
    }

    /**
     * Expected UTC time in milliseconds for the current year.
     */
    private static long utc(int month, int day, int hour, int minute, int second)
    {
        Calendar calendar = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        int year = calendar.get(Calendar.YEAR);
        calendar.clear();
        calendar.set(year, month - 1, day, hour, minute, second);
        return calendar.getTimeInMillis();
    }

    @Test
    void localTimeMonthIsBits26To29()
    {
        for(int month = 1; month <= 12; month++)
        {
            LocalTime localTime = localTime(localTimeParms1(15, month, 15, false), localTimeParms2(12, 0, 0, 0, 0));
            assertEquals(month, localTime.getMonth(), "Month " + month);
            assertEquals(15, localTime.getDay(), "Month " + month);
        }
    }

    @Test
    void localTimeMonthIsOneBased()
    {
        //B_MONTH 1 is January (table 7.74), with no UTC offset broadcast
        LocalTime localTime = localTime(localTimeParms1(15, 1, 15, false), localTimeParms2(12, 34, 56, 0, 0));
        assertFalse(localTime.hasUTCOffset());
        assertEquals(utc(1, 15, 12, 34, 56), localTime.getLocalTime());

        localTime = localTime(localTimeParms1(31, 12, 15, false), localTimeParms2(23, 59, 59, 0, 0));
        assertEquals(utc(12, 31, 23, 59, 59), localTime.getLocalTime());
    }

    @Test
    void localTimeUTCOffsetIsFourBitsPlusSign()
    {
        //Clause 6.7.1.4 examples: +4:30, local 11:00:00 is 06:30:00 UTC
        LocalTime localTime = localTime(localTimeParms1(10, 6, 4, false), localTimeParms2(11, 0, 0, 0, 2));
        assertTrue(localTime.hasUTCOffset());
        assertEquals(4 * 60 + 30, localTime.getUTCOffsetMinutes());
        assertEquals(utc(6, 10, 6, 30, 0), localTime.getLocalTime());

        //-6:45, local 20:00:00 is 02:45:00 UTC the next day
        localTime = localTime(localTimeParms1(10, 6, 6, true), localTimeParms2(20, 0, 0, 0, 3));
        assertEquals(-(6 * 60 + 45), localTime.getUTCOffsetMinutes());
        assertEquals(utc(6, 11, 2, 45, 0), localTime.getLocalTime());

        //+14:00 across a month end: local 1 March 05:00 is 28 or 29 February 15:00 UTC
        localTime = localTime(localTimeParms1(1, 3, 14, false), localTimeParms2(5, 0, 0, 0, 0));
        assertEquals(14 * 60, localTime.getUTCOffsetMinutes());
        assertEquals(utc(3, 1, 5, 0, 0) - 14 * 3600 * 1000L, localTime.getLocalTime());
    }

    @Test
    void localTimeUnbroadcastOffsetWithSignSetIsZero()
    {
        //UTC_OFFSET 1111 is 'not broadcast', whatever the sign bit
        LocalTime localTime = localTime(localTimeParms1(15, 7, 15, true), localTimeParms2(8, 0, 0, 0, 0));
        assertFalse(localTime.hasUTCOffset());
        assertEquals(0, localTime.getUTCOffsetMinutes());
        assertEquals(utc(7, 15, 8, 0, 0), localTime.getLocalTime());
    }

    @Test
    void massRegistrationWindowIsBits26To29()
    {
        //Table 7.76: reserved 5, Reg_Window 4, Aloha Mask 5; parms 2 is the MS address
        for(int window = 0; window <= 15; window++)
        {
            int parms1 = (window << 5) | 24;
            MassRegistration massRegistration = assertInstanceOf(MassRegistration.class,
                    announcement(ANNOUNCEMENT_MASS_REGISTRATION, parms1, 0x123456));
            assertEquals(window, massRegistration.getRegistrationWindow(), "Window " + window);
            assertEquals(24, massRegistration.getAlohaMask(), "Window " + window);
            assertEquals(0x123456, massRegistration.getDestinationRadio().getValue(), "Window " + window);
        }
    }

    /**
     * Creates a C_AHOY stun/revive (tables 7.22 and 6.19).
     */
    private static StunReviveKill stunRevive(boolean revive)
    {
        CorrectedBinaryMessage message = csbk(OPCODE_AHOY);
        message.load(16, 7, 0);                         //Service_Options_Mirror
        message.load(23, 1, revive ? 1 : 0);            //Service_Kind_Flag: 0 stun, 1 revive
        message.load(24, 1, 0);                         //Ambient Listening Service
        message.load(25, 1, 0);                         //G/I: individual
        message.load(26, 2, 0);                         //Appended_Blocks
        message.load(28, 4, SERVICE_KIND_SUPPLEMENTARY); //Service_Kind
        message.load(32, 24, 0x00ABCD);                 //Target address
        message.load(56, 24, STUNI);                    //Source address or gateway
        return assertInstanceOf(StunReviveKill.class, CSBKMessageFactory.create(null, message, null, null, 0L, 1));
    }

    @Test
    void stunAndReviveAreDistinguished()
    {
        StunReviveKill stun = stunRevive(false);
        assertTrue(stun.isStunCommand());
        assertFalse(stun.isReviveCommand());
        assertEquals("STUN", stun.getCommand());

        StunReviveKill revive = stunRevive(true);
        assertFalse(revive.isStunCommand());
        assertTrue(revive.isReviveCommand());
        assertEquals("REVIVE", revive.getCommand());
    }
}
