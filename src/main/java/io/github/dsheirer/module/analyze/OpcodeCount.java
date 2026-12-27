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

package io.github.dsheirer.module.analyze;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Count of the valid messages with one vendor-specific (non-standard) opcode, or one standard opcode that the decoder
 * doesn't recognize, that a signal transmitted.  The opcode inventory collects these so that the meaning of the
 * vendor's proprietary messages can be worked out later.
 *
 * @param message kind that carries the opcode, e.g. "TSBK OSP", "LC", "MAC", "CSBK", "Full LC" or "Proprietary"
 * @param vendor of the opcode, e.g. "MOTOROLA", or STANDARD for a standard opcode that isn't recognized
 * @param vendorId transmitted vendor (manufacturer) ID, or -1 when the protocol doesn't have one
 * @param opcode transmitted opcode value, or -1 when the message kind alone identifies it
 * @param name of the opcode in the decoder, or UNKNOWN when the decoder doesn't recognize it
 * @param count of valid messages
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OpcodeCount(String message, String vendor, int vendorId, int opcode, String name, long count)
{
    /**
     * Vendor of a standard opcode that the decoder doesn't recognize
     */
    public static final String STANDARD = "Standard";

    /**
     * Name of an opcode that the decoder doesn't recognize
     */
    public static final String UNKNOWN = "Unknown";

    /**
     * Largest count first, then by message, vendor ID and opcode
     */
    public static final Comparator<OpcodeCount> ORDER = Comparator.comparingLong(OpcodeCount::count).reversed()
        .thenComparing(OpcodeCount::message, Comparator.nullsFirst(Comparator.naturalOrder()))
        .thenComparingInt(OpcodeCount::vendorId).thenComparingInt(OpcodeCount::opcode);

    /**
     * Indicates if this counts the same opcode as the other: the same message, vendor ID and opcode
     */
    public boolean isSameOpcode(OpcodeCount other)
    {
        return other != null && Objects.equals(message, other.message) && vendorId == other.vendorId &&
            opcode == other.opcode;
    }

    /**
     * Copy with the count
     */
    public OpcodeCount withCount(long count)
    {
        return new OpcodeCount(message, vendor, vendorId, opcode, name, count);
    }

    /**
     * Vendor as shown, with its ID in hex, e.g. "MOTOROLA (90)", or "Standard"
     */
    @JsonIgnore
    public String getVendorLabel()
    {
        String label = vendor != null ? vendor : UNKNOWN;
        return vendorId >= 0 ? label + " (" + String.format("%02X", vendorId) + ")" : label;
    }

    /**
     * Message and opcode as shown, with the opcode in hex, e.g. "TSBK OSP 2F"
     */
    @JsonIgnore
    public String getOpcodeLabel()
    {
        if(opcode < 0)
        {
            return message != null ? message : "";
        }

        return (message != null ? message + " " : "") + String.format("%02X", opcode);
    }

    /**
     * Sum of the counts of the same opcodes in both lists, in display order
     * @param first counts, or null
     * @param second counts, or null
     * @return merged counts
     */
    public static List<OpcodeCount> merge(List<OpcodeCount> first, List<OpcodeCount> second)
    {
        Map<String,OpcodeCount> merged = new LinkedHashMap<>();

        for(List<OpcodeCount> counts: List.of(first != null ? first : List.<OpcodeCount>of(),
            second != null ? second : List.<OpcodeCount>of()))
        {
            for(OpcodeCount count: counts)
            {
                if(count != null)
                {
                    merged.merge(count.key(), count, (a, b) -> a.withCount(a.count() + b.count()));
                }
            }
        }

        List<OpcodeCount> sorted = new ArrayList<>(merged.values());
        sorted.sort(ORDER);
        return sorted;
    }

    /**
     * Key of the opcode, for merging counts
     */
    String key()
    {
        return message + "|" + vendorId + "|" + opcode;
    }
}
