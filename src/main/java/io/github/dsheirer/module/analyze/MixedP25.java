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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** A single channel observed carrying both P25 phases. Keep the individual decoder rows for inspection. */
public final class MixedP25
{
    public static final String NAME = "P25 Mixed Phase 1/2";
    public static final String PHASE_TWO = "P25 Phase 2";
    public static final String MODES = "Modes";

    private MixedP25()
    {
    }

    public static boolean isPhaseOne(String name)
    {
        return "P25 Phase 1 LSM".equals(name) || "P25 Phase 1 C4FM".equals(name);
    }

    public static boolean isSinglePhase(String name)
    {
        return isPhaseOne(name) || PHASE_TWO.equals(name);
    }

    public static boolean compatible(Map<String,String> first, Map<String,String> second)
    {
        for(String key: List.of("NAC", "System", "WACN"))
        {
            if(first.containsKey(key) && second.containsKey(key) && !first.get(key).equals(second.get(key)))
            {
                return false;
            }
        }
        return true;
    }

    public static String modes(String phaseOne)
    {
        return phaseOne + " (4800 baud) + P25 Phase 2 (6000 baud)";
    }

    /** Combine only independently identified phases when one is already the winning protocol. */
    static CandidateResult best(List<CandidateResult> results)
    {
        CandidateResult best = null;
        for(CandidateResult result: results)
        {
            if(result.group() != CandidateGroup.PROTOCOL || result.score() <= 0)
            {
                continue;
            }
            if(best == null)
            {
                best = result;
                if(!isSinglePhase(best.name()) || best.score() < 0.8)
                {
                    return best;
                }
            }
            else if(result.score() >= 0.8 && isSinglePhase(result.name()) &&
                isPhaseOne(best.name()) != isPhaseOne(result.name()))
            {
                CandidateResult one = isPhaseOne(best.name()) ? best : result;
                CandidateResult two = one == best ? result : best;
                if(!compatible(one.detailValues(), two.detailValues()) ||
                    "Control".equals(one.detailValues().get(ProtocolDetails.CHANNEL_TYPE)))
                {
                    return best;
                }

                Map<String,String> details = new LinkedHashMap<>(one.detailValues());
                two.detailValues().forEach(details::putIfAbsent);
                details.put(ProtocolDetails.CHANNEL_TYPE, "Traffic");
                details.put(MODES, modes(one.name()));
                String text = details.entrySet().stream().map(e -> e.getKey() + " " + e.getValue())
                    .collect(Collectors.joining(" · "));
                return new CandidateResult(NAME, CandidateGroup.PROTOCOL, Math.min(one.score(), two.score()),
                    one.validMessages() + two.validMessages(), one.invalidMessages() + two.invalidMessages(),
                    text, null, Collections.unmodifiableMap(details), OpcodeCount.merge(one.opcodes(), two.opcodes()));
            }
        }
        return best;
    }
}
