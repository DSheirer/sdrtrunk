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

package io.github.dsheirer.web.api;

import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition;
import io.github.dsheirer.source.tuner.TunerController;
import io.github.dsheirer.source.tuner.configuration.TunerConfiguration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a client can set in a tuner's configuration: each field of the configuration JSON with its kind, the choices
 * for a field that takes one of a fixed set of values, and the range of a numeric field where it is known.
 *
 * Two sources: the configuration class gives every field, its kind and the choices of enumerated fields, for any
 * tuner type.  The connected device adds what only it knows, for example the sample rates it supports or its antenna
 * names, the same way the desktop tuner editors fill in their controls: see {@link TunerDeviceOptions}.
 */
public final class TunerOptions
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private TunerOptions()
    {
    }

    /**
     * Options of a tuner's configuration
     * @param type of the configuration, as in its JSON
     * @param fields in the order of the configuration JSON
     * @param device true when the tuner is running and the options include what its device supports; false when
     * they come from the configuration type alone, for example while the tuner is disabled
     */
    public record OptionsView(String type, List<FieldOption> fields, boolean device) {}

    /**
     * A configuration field
     * @param name as in the configuration JSON
     * @param kind boolean, integer, number, string, enum or object
     * @param readOnly true when a configuration update ignores the field
     * @param minimum lowest value, when known
     * @param maximum highest value, when known
     * @param choices the values the field can take, or null when it isn't limited to a list
     */
    public record FieldOption(String name, String kind, boolean readOnly, Number minimum, Number maximum,
                              List<Choice> choices)
    {
        FieldOption withRange(Number min, Number max)
        {
            return new FieldOption(name, kind, readOnly, min, max, choices);
        }

        FieldOption withChoices(List<Choice> values)
        {
            return new FieldOption(name, kind, readOnly, minimum, maximum, values);
        }
    }

    /**
     * A value that a field can take
     * @param value to put in the configuration JSON
     * @param label for display
     */
    public record Choice(JsonNode value, String label)
    {
        public static Choice of(Object value, String label)
        {
            return new Choice(MAPPER.valueToTree(value), label);
        }
    }

    /**
     * Options of the configuration
     * @param configuration of the tuner
     * @param controller of the connected tuner, or null when it isn't running
     * @param readOnly field names that an update ignores
     */
    public static OptionsView of(TunerConfiguration configuration, TunerController controller,
                                 Collection<String> readOnly)
    {
        Map<String,FieldOption> fields = fromType(configuration.getClass(), readOnly);
        TunerDeviceOptions.addStatic(configuration, fields);
        boolean device = controller != null && TunerDeviceOptions.addDevice(controller, fields);

        //Order the fields as the configuration JSON has them.  Setters that only read older configuration files,
        //which the JSON doesn't have, are left out.
        JsonNode tree = TunerConfigurationJson.toTree(configuration);
        Map<String,FieldOption> ordered = new LinkedHashMap<>();
        Iterator<String> names = tree.fieldNames();

        while(names.hasNext())
        {
            String name = names.next();

            if(fields.containsKey(name))
            {
                ordered.put(name, fields.remove(name));
            }
        }

        return new OptionsView(tree.path("type").asText(null), new ArrayList<>(ordered.values()), device);
    }

    /**
     * Fields of a configuration class that a configuration update can set
     */
    static Map<String,FieldOption> fromType(Class<?> type, Collection<String> readOnly)
    {
        return fromDescription(MAPPER.getDeserializationConfig().introspect(MAPPER.constructType(type)), readOnly);
    }

    /**
     * Fields of a configuration as a JSON mapper reads it: kind, and the choices of enumerated fields.  Also used for
     * the playlist's decode configurations.
     */
    static Map<String,FieldOption> fromDescription(BeanDescription description, Collection<String> readOnly)
    {
        Map<String,FieldOption> fields = new LinkedHashMap<>();

        for(BeanPropertyDefinition property: description.findProperties())
        {
            if(!property.couldDeserialize())
            {
                continue;
            }

            Class<?> raw = property.getPrimaryType().getRawClass();
            List<Choice> choices = null;
            String kind;

            if(raw == boolean.class || raw == Boolean.class)
            {
                kind = "boolean";
            }
            else if(raw == int.class || raw == long.class || raw == short.class || raw == byte.class ||
                raw == Integer.class || raw == Long.class || raw == Short.class || raw == Byte.class)
            {
                kind = "integer";
            }
            else if(raw == double.class || raw == float.class || Number.class.isAssignableFrom(raw))
            {
                kind = "number";
            }
            else if(raw == String.class)
            {
                kind = "string";
            }
            else if(raw.isEnum())
            {
                kind = "enum";
                choices = new ArrayList<>();

                for(Object constant: raw.getEnumConstants())
                {
                    choices.add(Choice.of(constant, constant.toString()));
                }
            }
            else
            {
                kind = "object";
            }

            fields.put(property.getName(), new FieldOption(property.getName(), kind,
                readOnly.contains(property.getName()), null, null, choices));
        }

        return fields;
    }
}
