/*
 * *****************************************************************************
 * Copyright (C) 2014-2023 Dennis Sheirer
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
package io.github.dsheirer.protocol;

import java.util.EnumSet;

/**
 * Binary protocols supported within this application
 */
public enum Protocol
{
    AM("AM", "AM", 0),
    APCO25("APCO-25", "APCO25PHASE1", 9600),
    P25_HVD("P25 HVD", "P25HVD", 19200),
    APCO25_PHASE2("APCO-25 P2", "APCO25PHASE2", 12000),
    EDACS("EDACS", "EDACS", 9600),
    APRS("APRS", "APRS", 1200),
    ARS("ARS", "ARS", 0),
    CELLOCATOR("CELLOCATOR", "CELLOCATOR", 0),
    CTCSS("CTCSS", "CTCSS", 0),
    CW("CW", "CW", 0),
    DCS("DCS", "DCS", 134),
    DGPS("DGPS", "DGPS", 9600),
    FSK4_9600("4FSK 9600", "4FSK 9600", 19200),
    DMR("DMR", "DMR", 9600),
    DPMR("dPMR", "DPMR", 4800),
    DSTAR("D-STAR", "DSTAR", 4800),
    FLEETSYNC("Fleetsync", "FLEETSYNC", 1200),
    FLEX("FLEX", "FLEX", 1600),
    IPV4("IPV4", "IPV4", 0),
    LOJACK("LoJack", "LOJACK", 1200),
    LRRP("LRRP", "LRRP", 0),
    LTR("LTR", "LTR", 300),
    LTR_NET("LTR-Net", "LTRNET", 300),
    M17("M17", "M17", 9600),
    NBFM("NBFM", "NBFM", 0),
    MDC1200("MDC-1200", "MDC1200", 1200),
    MPT1327("MPT-1327", "MPT1327", 1200),
    MOTOROLA_TYPE_II("Motorola Type II", "MOTOROLA_TYPE_II", 3600),
    NXDN("NXDN", "NXDN", 9600),
    OPENSKY("OpenSky", "OPENSKY", 19200),
    PASSPORT("Passport", "PASSPORT", 300),
    POCSAG("POCSAG", "POCSAG", 1200),
    TAIT1200("Tait 1200", "TAIT1200", 1200),
    TETRA("TETRA", "TETRA", 36000),
    TETRAPOL("TETRAPOL", "TETRAPOL", 8000),
    UDP("UDP", "UDP", 0),
    YSF("YSF", "YSF", 9600),
    UNKNOWN("Unknown", "UNKNOWN", 0);

    private String mLabel;
    private String mFileNameLabel;
    private int mBitRate;

    Protocol(String label, String fileNameLabel, int bitRate)
    {
        mLabel = label;
        mFileNameLabel = fileNameLabel;
        mBitRate = bitRate;
    }

    public static EnumSet<Protocol> TALKGROUP_PROTOCOLS = EnumSet.of(AM, APCO25, DMR, DPMR, EDACS, FLEETSYNC, LTR, LTR_NET,
        MOTOROLA_TYPE_II, MPT1327, NBFM, NXDN, OPENSKY, PASSPORT, TETRA, TETRAPOL, YSF);

    public static EnumSet<Protocol> RADIO_ID_PROTOCOLS = EnumSet.of(APCO25, DMR, DPMR, EDACS, FLEX, MDC1200, MOTOROLA_TYPE_II,
        NXDN, OPENSKY, PASSPORT, POCSAG, TETRA, TETRAPOL);

    public static final EnumSet<Protocol> IDENTIFIER_FORMAT_PROTOCOLS = EnumSet.copyOf(TALKGROUP_PROTOCOLS);

    static
    {
        IDENTIFIER_FORMAT_PROTOCOLS.addAll(RADIO_ID_PROTOCOLS);
    }

    @Override
    public String toString()
    {
        return mLabel;
    }

    public String getFileNameLabel()
    {
        return mFileNameLabel;
    }

    public int getBitRate()
    {
        return mBitRate;
    }
}
