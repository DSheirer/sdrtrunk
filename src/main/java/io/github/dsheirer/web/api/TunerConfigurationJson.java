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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.dsheirer.source.tuner.configuration.TunerConfiguration;
import java.io.IOException;

/**
 * Tuner configurations as JSON for the web API: the same JSON as the tuner configuration file, but strict, so that
 * an unknown (mistyped) field is an error instead of being ignored.
 */
public final class TunerConfigurationJson
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private TunerConfigurationJson()
    {
    }

    /**
     * JSON of the configuration, with its 'type'
     */
    public static JsonNode toTree(TunerConfiguration configuration)
    {
        return MAPPER.valueToTree(configuration);
    }

    /**
     * Reads JSON text
     */
    public static JsonNode readTree(String json) throws IOException
    {
        return MAPPER.readTree(json);
    }

    /**
     * New configuration from the JSON, which names the type
     * @throws IOException for an unknown type or field, or a bad value
     */
    public static TunerConfiguration parse(JsonNode json) throws IOException
    {
        return MAPPER.treeToValue(json, TunerConfiguration.class);
    }

    /**
     * Copies the values of the JSON into the existing configuration object, which the tuner, the tuner configuration
     * manager and an open tuner editor share.  Parse the JSON first to check it: this can leave the configuration
     * partly changed when the JSON isn't valid.
     * @param configuration to change
     * @param json with the same type as the configuration; its 'type' isn't checked here
     * @throws IOException for an unknown field or a bad value
     */
    public static void merge(TunerConfiguration configuration, JsonNode json) throws IOException
    {
        //The object's class is the type: updating it doesn't take the 'type' discriminator
        JsonNode values = json;

        if(json instanceof ObjectNode object && object.has("type"))
        {
            ObjectNode copy = object.deepCopy();
            copy.remove("type");
            values = copy;
        }

        MAPPER.readerForUpdating(configuration).readValue(values);
    }
}
