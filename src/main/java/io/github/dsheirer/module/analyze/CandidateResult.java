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

import java.util.List;
import java.util.Map;

/**
 * Result of one candidate protocol or signaling decoder at a point in the analysis.
 *
 * @param name of the candidate, e.g. "DMR"
 * @param group of the candidate
 * @param score from 0 to 1 of how well the signal matches the candidate
 * @param validMessages that the candidate's decoder produced
 * @param invalidMessages that the candidate's decoder produced, e.g. failed CRC checks
 * @param details of the system, e.g. "Color Code 1, Site 2", or null
 * @param status of a candidate that couldn't run, e.g. an unsupported sample rate, or null
 * @param detailValues of the system by label, e.g. "Site" to "1-2", in display order: the values behind the details
 * @param opcodes inventory of the vendor-specific and unrecognized opcodes in the valid messages, largest count first
 */
public record CandidateResult(String name, CandidateGroup group, double score, int validMessages,
                              int invalidMessages, String details, String status, Map<String,String> detailValues,
                              List<OpcodeCount> opcodes)
{
    public CandidateResult
    {
        detailValues = detailValues != null ? detailValues : Map.of();
        opcodes = opcodes != null ? List.copyOf(opcodes) : List.of();
    }

    /**
     * Constructs an instance without an opcode inventory
     */
    public CandidateResult(String name, CandidateGroup group, double score, int validMessages, int invalidMessages,
                           String details, String status, Map<String,String> detailValues)
    {
        this(name, group, score, validMessages, invalidMessages, details, status, detailValues, List.of());
    }

    /**
     * Constructs an instance without detail values
     */
    public CandidateResult(String name, CandidateGroup group, double score, int validMessages, int invalidMessages,
                           String details, String status)
    {
        this(name, group, score, validMessages, invalidMessages, details, status, Map.of(), List.of());
    }

    /**
     * Evidence for the score, e.g. "41 valid / 2 invalid", or the status of a candidate that couldn't run
     */
    public String evidence()
    {
        if(status != null)
        {
            return status;
        }

        if(validMessages == 0 && invalidMessages == 0)
        {
            return "No messages";
        }

        return validMessages + " valid" + (invalidMessages > 0 ? " / " + invalidMessages + " invalid" : "");
    }
}
