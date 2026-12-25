/*
 * *****************************************************************************
 * Copyright (C) 2014-2025 Dennis Sheirer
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
package io.github.dsheirer.module.decode;

import io.github.dsheirer.protocol.Protocol;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;

/**
 * Enumeration of decoder types
 */
public enum DecoderType
{
    //Primary Decoders
    AM("AM", "AM", Protocol.UNKNOWN),
    APRS("APRS", "APRS", Protocol.APRS),
    DGPS("DGPS", "DGPS", Protocol.DGPS),
    DMR("DMR", "DMR", Protocol.DMR),
    DPMR("dPMR", "dPMR", Protocol.DPMR),
    DSTAR("D-STAR", "D-STAR", Protocol.DSTAR),
    LTR("LTR", "LTR", Protocol.LTR),
    LTR_NET("LTR-Net", "LTR-Net", Protocol.LTR_NET),
    M17("M17", "M17", Protocol.M17),
    MPT1327("MPT1327", "MPT1327", Protocol.MPT1327),
    NBFM("NBFM", "NBFM", Protocol.NBFM),
    NXDN("NXDN", "NXDN", Protocol.NXDN),
    PASSPORT("Passport", "Passport", Protocol.PASSPORT),
    TETRA("TETRA", "TETRA", Protocol.TETRA),
    TETRAPOL("TETRAPOL", "TETRAPOL", Protocol.TETRAPOL),
    YSF("Yaesu System Fusion (YSF)", "YSF", Protocol.YSF),
    OPENSKY("OpenSky", "OpenSky", Protocol.OPENSKY),
    P25_HVD("P25 HVD", "P25 HVD", Protocol.P25_HVD),
    P25_PHASE1("P25 Phase 1", "P25-1", Protocol.APCO25),
    P25_PHASE2("P25 Phase 2", "P25-2", Protocol.APCO25_PHASE2),
    EDACS("EDACS", "EDACS", Protocol.EDACS),
    MOTOROLA_TYPE_II("Motorola Type II", "Moto T2", Protocol.MOTOROLA_TYPE_II),

    //Auxiliary Decoders
    DCS("Digital Coded Squelch (DCS)", "DCS", Protocol.DCS),
    FSK4_9600("4FSK 9600 (50-symbol blocks)", "4FSK 9600", Protocol.FSK4_9600),
    CTCSS("Continuous Tone Squelch", "CTCSS", Protocol.CTCSS),
    CW_ID("Morse Code ID (CW)", "CW ID", Protocol.CW),
    FLEETSYNC2("Fleetsync II", "Fleetsync2", Protocol.FLEETSYNC),
    LJ_1200("LJ1200 173.075", "LJ1200", Protocol.LOJACK),
    MDC1200("MDC1200", "MDC1200", Protocol.MDC1200),
    PAGER("Pager (POCSAG/FLEX)", "Pager", Protocol.UNKNOWN),
    TAIT_1200("Tait 1200", "Tait 1200", Protocol.TAIT1200);

    private final String mDisplayString;
    private final String mShortDisplayString;
    private final Protocol mProtocol;

    DecoderType(String displayString, String shortDisplayString, Protocol protocol)
    {
        mDisplayString = displayString;
        mShortDisplayString = shortDisplayString;
        mProtocol = protocol;
    }

    /**
     * Primary decoders that operate on I/Q sample streams
     */
    public static final EnumSet<DecoderType> PRIMARY_DECODERS = EnumSet.of(AM, APRS, DGPS, DMR, DPMR, DSTAR, LTR, LTR_NET, M17,
            MPT1327, NBFM, NXDN, OPENSKY, P25_HVD, P25_PHASE1, P25_PHASE2, EDACS, MOTOROLA_TYPE_II, PASSPORT, TETRA, TETRAPOL, YSF);

    /**
     * Auxiliary decoders for channel audio or baseband samples
     */
    public static final EnumSet<DecoderType> AUX_DECODERS = EnumSet.of(CW_ID, DCS, FSK4_9600, FLEETSYNC2, LJ_1200, MDC1200,
        PAGER, TAIT_1200);

    /**
     * Decoders that produce a (recordable) bitstream
     */
    public static final EnumSet<DecoderType> BITSTREAM_DECODERS = EnumSet.of(APRS, DMR, DPMR, DSTAR, EDACS, M17, MOTOROLA_TYPE_II,
            MPT1327, NXDN, OPENSKY, P25_HVD, P25_PHASE1, P25_PHASE2, TETRA, TETRAPOL, YSF);

    /**
     * Decoders that produce (recordable) MBE audio codec frames
     */
    public static final EnumSet<DecoderType> MBE_AUDIO_CODEC_DECODERS = EnumSet.of(DMR, DPMR, DSTAR, EDACS, NXDN,
            P25_PHASE1, P25_PHASE2);

    /**
     * Decoders that produce talker aliases
     */
    public static final EnumSet<DecoderType> TALKER_ALIAS_DECODERS = EnumSet.of(DMR, NXDN, P25_PHASE1, P25_PHASE2);

    /**
     * Primary decoders in alphabetical order by display name, for presentation to the user
     */
    public static List<DecoderType> getSortedPrimaryDecoders()
    {
        return PRIMARY_DECODERS.stream()
            .sorted(Comparator.comparing(DecoderType::getDisplayString, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    public Protocol getProtocol()
    {
        return mProtocol;
    }

    public String getDisplayString()
    {
        return mDisplayString;
    }

    public String getShortDisplayString()
    {
        return mShortDisplayString;
    }

    @Override
    public String toString()
    {
        return mDisplayString;
    }

    /**
     * Indicates if the decoder type produces a (recordable) bitstream
     */
    public boolean providesBitstream()
    {
        return BITSTREAM_DECODERS.contains(this);
    }

    /**
     * Indicates if the decoder type produces (recordable) MBE audio codec frames
     */
    public boolean providesMBEAudioFrames()
    {
        return MBE_AUDIO_CODEC_DECODERS.contains(this);
    }

    /**
     * Indicates if the decoder type produces talker aliases
     */
    public boolean providesTalkerAlias()
    {
        return TALKER_ALIAS_DECODERS.contains(this);
    }
}
