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

package io.github.dsheirer.module.decode.squelch.dcs;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

/**
 * DCS codes as defined in ETSI TS 103 236 V1.1.1
 *
 * Code values are the bit reversed integer values of the 23-bit binary sequence representation, to align with the
 * transmitted format.  An inverted (I) code is the normal (N) code transmitted with inverted polarity, so its value is
 * the 23-bit complement of the normal code's value.
 *
 * The receiver sees a continuous stream, so a code can be decoded at any of the 23 bit rotations of its value.  Every
 * inverted code's stream is a rotation of a normal code's stream (e.g. 023 inverted is 047 normal), and 526 and 645
 * normal (325 inverted) are rotations of each other.  Codes that share a stream are equivalent: a receiver can't tell
 * them apart.
 * 
 * Extended the list of codes from original 83 found in the above referenced specification to the commonly used 104 codes
 * supported in most modern day radios by calculating the Golay values, applying the offset and storing the values bit
 * reversed in decimal notation. - by Paul Donahue (pauldonahue) with help of MS Copilot.
 */
public enum DCSCode
{
    //Inverted codes
    I023(1831368),
    I025(2879636),
    I026(4977196),
    I031(3403834),
    I032(5501570),
    I036(4453399),
    I043(1963154),
    I047(913927),
    I051(3536224),
    I053(1438377),
    I054(6682244),
    I065(2749346),
    I071(3273484),
    I072(5370292),
    I073(1176773),
    I074(6418664),
    I114(6747177),
    I115(2552152),
    I116(4649952),
    I122(5960994),
    I125(2814223),
    I131(3338657),
    I132(5436185),
    I134(6484549),
    I143(1897737),
    I145(2946133),
    I152(5568067),
    I155(2421358),
    I156(4518102),
    I162(5830164),
    I165(2683449),
    I172(5304367),
    I174(6353267),
    I205(3109700),
    I212(5730642),
    I223(1799284),
    I225(2848040),
    I226(4945808),
    I243(1929518),
    I244(7173379),
    I245(2977906),
    I246(5075658),
    I251(3502300),
    I252(5599844),
    I255(2455113),
    I261(3764363),
    I263(1668930),
    I265(2717214),
    I266(4813990),
    I271(3241648),
    I274(6387028),
    I306(5140583),
    I311(3568241),
    I315(2520292),
    I325(2782387),
    I331(3306525),
    I332(5404325),
    I343(1863861),
    I346(5010257),
    I351(3436871),
    I356(4486506),
    I364(6845172),
    I365(2652037),
    I371(3176235),
    I411(3650696),
    I412(5748272),
    I413(1553217),
    I423(1815318),
    I431(3388132),
    I432(5484636),
    I445(2995984),
    I446(5092776),
    I452(5616902),
    I454(6665306),
    I455(2470187),
    I462(5879121),
    I464(6927373),
    I465(2732412),
    I466(4830148),
    I503(2012385),
    I506(5158661),
    I516(4632894),
    I523(1749645),
    I526(4895081),
    I532(5419463),
    I546(5026867),
    I565(2666727),
    I606(5190434),
    I612(5714828),
    I624(7025287),
    I627(733247),
    I631(3356504),
    I632(5453280),
    I645(2962092),
    I654(6631910),
    I662(5845229),
    I664(6894001),
    I703(1978717),
    I712(5648919),
    I723(1718065),
    I731(3290819),
    I732(5387387),
    I734(6436135),
    I743(1847915),
    I754(6566013),

    //Normal codes
    N023(6557239),
    N025(5508971),
    N026(3411411),
    N031(4984773),
    N032(2887037),
    N036(3935208),
    N043(6425453),
    N047(7474680),
    N051(4852383),
    N053(6950230),
    N054(1706363),
    N065(5639261),
    N071(5115123),
    N072(3018315),
    N073(7211834),
    N074(1969943),
    N114(1641430),
    N115(5836455),
    N116(3738655),
    N122(2427613),
    N125(5574384),
    N131(5049950),
    N132(2952422),
    N134(1904058),
    N143(6490870),
    N145(5442474),
    N152(2820540),
    N155(5967249),
    N156(3870505),
    N162(2558443),
    N165(5705158),
    N172(3084240),
    N174(2035340),
    N205(5278907),
    N212(2657965),
    N223(6589323),
    N225(5540567),
    N226(3442799),
    N243(6459089),
    N244(1215228),
    N245(5410701),
    N246(3312949),
    N251(4886307),
    N252(2788763),
    N255(5933494),
    N261(4624244),
    N263(6719677),
    N265(5671393),
    N266(3574617),
    N271(5146959),
    N274(2001579),
    N306(3248024),
    N311(4820366),
    N315(5868315),
    N325(5606220),
    N331(5082082),
    N332(2984282),
    N343(6524746),
    N346(3378350),
    N351(4951736),
    N356(3902101),
    N364(1543435),
    N365(5736570),
    N371(5212372),
    N411(4737911),
    N412(2640335),
    N413(6835390),
    N423(6573289),
    N431(5000475),
    N432(2903971),
    N445(5392623),
    N446(3295831),
    N452(2771705),
    N454(1723301),
    N455(5918420),
    N462(2509486),
    N464(1461234),
    N465(5656195),
    N466(3558459),
    N503(6376222),
    N506(3229946),
    N516(3755713),
    N523(6638962),
    N526(3493526),
    N532(2969144),
    N546(3361740),
    N565(5721880),
    N606(3198173),
    N612(2673779),
    N624(1363320),
    N627(7655360),
    N631(5032103),
    N632(2935327),
    N645(5426515),
    N654(1756697),
    N662(2543378),
    N664(1494606),
    N703(6409890),
    N712(2739688),
    N723(6670542),
    N731(5097788),
    N732(3001220),
    N734(1952472),
    N743(6540692),
    N754(1822594),
    UNKNOWN(0);

    private int mValue;

    DCSCode(int value)
    {
        mValue = value;
    }

    /**
     * Inverted DCS codes
     */
    public static final EnumSet<DCSCode> INVERTED_CODES = EnumSet.range(I023, I754);

    /**
     * Standard DCS codes
     */
    public static final EnumSet<DCSCode> STANDARD_CODES = EnumSet.range(N023,N754);

    /**
     * Lookup map for quickly finding a DCS code from the received value.  Only normal codes are in the map: every
     * stream contains a rotation of a normal code's value, and each stream then matches once per codeword.
     */
    private static final Map<Integer,DCSCode> CODE_MAP = new HashMap<>();

    /**
     * Codes that share a stream with each code, including the code itself.
     */
    private static final Map<DCSCode,EnumSet<DCSCode>> EQUIVALENT_CODES = new EnumMap<>(DCSCode.class);

    static
    {
        for(DCSCode code: STANDARD_CODES)
        {
            CODE_MAP.put(code.getValue(), code);
        }

        for(DCSCode code: EnumSet.range(I023, N754))
        {
            EnumSet<DCSCode> equivalents = EnumSet.noneOf(DCSCode.class);

            for(DCSCode other: EnumSet.range(I023, N754))
            {
                if(isRotation(code.getValue(), other.getValue()))
                {
                    equivalents.add(other);
                }
            }

            EQUIVALENT_CODES.put(code, equivalents);
        }
    }

    /**
     * Indicates if the 23-bit value b is one of the 23 bit rotations of value a.
     */
    private static boolean isRotation(int a, int b)
    {
        for(int x = 0; x < 23; x++)
        {
            if(((a << x | a >>> (23 - x)) & 0x7FFFFF) == b)
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Codes that a receiver can't tell apart from this code because they share its stream, including this code.
     * @return equivalent codes
     */
    public EnumSet<DCSCode> getEquivalentCodes()
    {
        EnumSet<DCSCode> equivalents = EQUIVALENT_CODES.get(this);
        return equivalents != null ? EnumSet.copyOf(equivalents) : EnumSet.of(this);
    }

    /**
     * Integer value of the code from transmitted bits.
     * @return value
     */
    public int getValue()
    {
        return mValue;
    }

    /**
     * Indicates if this is an inverted DCS code (true) or a normal DCS code (false).
     * @return true if inverted.
     */
    public boolean isInverted()
    {
        return INVERTED_CODES.contains(this);
    }

    @Override
    public String toString()
    {
        return "DCS-" + name().substring(1, 4) + (isInverted() ? " Inverted" : "");
    }

    /**
     * Indicates if the received value maps to a normal DCS code.  An inverted code is received as the equivalent
     * normal code (see getEquivalentCodes()).
     * @param value to test
     * @return true if the value matches a DCS code.
     */
    public static boolean hasValue(int value)
    {
        return CODE_MAP.containsKey(value);
    }

    /**
     * Get the normal DCS code that matches the received value, otherwise return UNKNOWN.
     * @param value to lookup
     * @return matching DCS code or UNKNOWN.
     */
    public static DCSCode fromValue(int value)
    {
        DCSCode code = CODE_MAP.get(value);

        if(code == null)
        {
            code = UNKNOWN;
        }

        return code;
    }
}
