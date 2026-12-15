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

import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.message.IMessage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * High-level system details that a candidate's valid messages carry, e.g. the system, site and color code.  Each
 * detail counts the times each value was seen, and reports the most frequent value, so that a rare false decode
 * doesn't replace the real value.
 */
public class ProtocolDetails
{
    /**
     * Identifier forms reported as details, with their labels
     */
    private static final Map<Form,String> FORM_LABELS = new LinkedHashMap<>();

    static
    {
        FORM_LABELS.put(Form.WACN, "WACN");
        FORM_LABELS.put(Form.SYSTEM, "System");
        FORM_LABELS.put(Form.NETWORK, "Network");
        FORM_LABELS.put(Form.SITE, "Site");
        FORM_LABELS.put(Form.NETWORK_ACCESS_CODE, "NAC");
        FORM_LABELS.put(Form.RAN, "RAN");
        FORM_LABELS.put(Form.LOCATION_REGISTRATION_AREA, "LRA");
        FORM_LABELS.put(Form.CALLSIGN, "Callsign");
    }

    /**
     * Display order of the details: the larger network units first (system before site), then the access codes
     */
    private static final List<String> LABEL_ORDER = List.of("WACN", "System", "Network", "Area", "Site", "NAC", "RAN",
        "LRA", "Callsign");

    private final Map<String,Map<String,Integer>> mValues = new LinkedHashMap<>();
    private final BiConsumer<IMessage,ProtocolDetails> mExtractor;

    /**
     * Constructs an instance
     * @param extractor of protocol-specific details that the message identifiers don't carry, e.g. the DMR color
     * code, or null
     */
    public ProtocolDetails(BiConsumer<IMessage,ProtocolDetails> extractor)
    {
        mExtractor = extractor;
    }

    /**
     * Collects the details of a valid message
     */
    public void add(IMessage message)
    {
        List<Identifier> identifiers = message.getIdentifiers();

        if(identifiers != null)
        {
            for(Identifier identifier: identifiers)
            {
                String label = identifier != null ? FORM_LABELS.get(identifier.getForm()) : null;

                if(label != null && identifier.getValue() != null)
                {
                    add(label, identifier.toString());
                }
            }
        }

        if(mExtractor != null)
        {
            mExtractor.accept(message, this);
        }
    }

    /**
     * Counts a value of a detail
     * @param label of the detail, e.g. "Color Code"
     * @param value seen
     */
    public void add(String label, String value)
    {
        if(value != null && !value.isEmpty())
        {
            mValues.computeIfAbsent(label, k -> new LinkedHashMap<>()).merge(value, 1, Integer::sum);
        }
    }

    /**
     * Clears the collected details
     */
    public void clear()
    {
        mValues.clear();
    }

    /**
     * Most frequent value of each detail, in display order, e.g. "Color Code 1", or an empty list
     */
    public List<String> getDetails()
    {
        List<String> details = new ArrayList<>();
        List<String> labels = new ArrayList<>(LABEL_ORDER);

        //Form details in their display order, then protocol details in the order they were first seen
        for(String label: mValues.keySet())
        {
            if(!labels.contains(label))
            {
                labels.add(label);
            }
        }

        for(String label: labels)
        {
            Map<String,Integer> values = mValues.get(label);

            if(values != null && !values.isEmpty())
            {
                String best = null;
                int bestCount = 0;

                for(Map.Entry<String,Integer> entry: values.entrySet())
                {
                    if(entry.getValue() > bestCount)
                    {
                        best = entry.getKey();
                        bestCount = entry.getValue();
                    }
                }

                details.add(best.startsWith(label) ? best : label + " " + best);
            }
        }

        return details;
    }
}
