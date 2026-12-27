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

package io.github.dsheirer.web;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.dsheirer.source.tuner.configuration.TunerConfiguration;
import io.github.dsheirer.source.tuner.airspy.AirspyTunerConfiguration;
import io.github.dsheirer.source.tuner.airspy.AirspyTunerController;
import io.github.dsheirer.source.tuner.ITunerErrorListener;
import io.github.dsheirer.source.tuner.bladerf.BladeRfSampleFormat;
import io.github.dsheirer.source.tuner.bladerf.BladeRfTunerConfiguration;
import io.github.dsheirer.source.tuner.bladerf.BladeRfTunerController;
import io.github.dsheirer.source.tuner.rtl.RTL2832TunerController;
import io.github.dsheirer.source.tuner.rtl.e4k.E4KTunerConfiguration;
import io.github.dsheirer.source.tuner.sdrplay.RspSampleRate;
import io.github.dsheirer.source.tuner.sdrplay.rsp1a.Rsp1aTunerConfiguration;
import io.github.dsheirer.web.api.TunerConfigurationJson;
import io.github.dsheirer.web.api.TunerOptions;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the web API's tuner configuration JSON with every tuner configuration type.
 */
public class TunerConfigurationJsonTest
{
    private static List<TunerConfiguration> allTypes() throws Exception
    {
        List<TunerConfiguration> configurations = new ArrayList<>();
        addTypes(TunerConfiguration.class, configurations);
        return configurations;
    }

    /**
     * Adds an instance of each concrete subtype, including the subtypes of abstract subtypes (for example RSP).
     */
    private static void addTypes(Class<?> base, List<TunerConfiguration> configurations) throws Exception
    {
        JsonSubTypes subTypes = base.getAnnotation(JsonSubTypes.class);

        if(subTypes == null)
        {
            return;
        }

        for(JsonSubTypes.Type type: subTypes.value())
        {
            Class<?> subType = type.value();

            if(subType == base || configurations.stream().anyMatch(c -> c.getClass() == subType))
            {
                continue;
            }

            if(java.lang.reflect.Modifier.isAbstract(subType.getModifiers()))
            {
                addTypes(subType, configurations);
                continue;
            }

            try
            {
                configurations.add((TunerConfiguration)subType.getConstructor(String.class).newInstance("unit-test"));
            }
            catch(NoSuchMethodException e)
            {
                TunerConfiguration configuration = (TunerConfiguration)subType.getConstructor().newInstance();
                configuration.setUniqueID("unit-test");
                configurations.add(configuration);
            }
        }
    }

    @Test
    void everyTypeRoundTrips() throws Exception
    {
        List<TunerConfiguration> configurations = allTypes();
        assertFalse(configurations.isEmpty());

        for(TunerConfiguration configuration: configurations)
        {
            JsonNode tree = TunerConfigurationJson.toTree(configuration);
            assertFalse(tree.path("type").asText().isEmpty(), configuration.getClass().getSimpleName());
            TunerConfiguration parsed = TunerConfigurationJson.parse(tree);
            assertEquals(configuration.getClass(), parsed.getClass());
            assertEquals(tree, TunerConfigurationJson.toTree(parsed), configuration.getClass().getSimpleName());
        }
    }

    @Test
    void mergeChangesTheSameObject() throws Exception
    {
        for(TunerConfiguration configuration: allTypes())
        {
            String name = configuration.getClass().getSimpleName();
            ObjectNode tree = (ObjectNode)TunerConfigurationJson.toTree(configuration);
            tree.put("frequencyCorrection", 2.5);
            tree.put("autoPPMCorrectionEnabled", !configuration.getAutoPPMCorrectionEnabled());
            boolean auto = !configuration.getAutoPPMCorrectionEnabled();

            TunerConfiguration before = configuration;
            TunerConfigurationJson.merge(configuration, tree);

            assertSame(before, configuration);
            assertEquals(2.5, configuration.getFrequencyCorrection(), name);
            assertEquals(auto, configuration.getAutoPPMCorrectionEnabled(), name);
            assertEquals(tree, TunerConfigurationJson.toTree(configuration), name);
        }
    }

    @Test
    void unknownFieldsAndTypesAreRefused() throws Exception
    {
        TunerConfiguration configuration = allTypes().getFirst();
        ObjectNode tree = (ObjectNode)TunerConfigurationJson.toTree(configuration);
        tree.put("frequencyCorection", 1.0);
        assertThrows(Exception.class, () -> TunerConfigurationJson.parse(tree));

        ObjectNode unknownType = (ObjectNode)TunerConfigurationJson.toTree(configuration);
        unknownType.put("type", "noSuchTunerConfiguration");
        assertThrows(Exception.class, () -> TunerConfigurationJson.parse(unknownType));
    }

    @Test
    void optionsDescribeTheConfiguration() throws Exception
    {
        for(TunerConfiguration configuration: allTypes())
        {
            String name = configuration.getClass().getSimpleName();
            ObjectNode tree = (ObjectNode)TunerConfigurationJson.toTree(configuration);
            TunerOptions.OptionsView options = TunerOptions.of(configuration, null, List.of("frequency", "uniqueID",
                "path"));
            assertEquals(tree.path("type").asText(), options.type(), name);
            assertFalse(options.device(), name);

            for(TunerOptions.FieldOption field: options.fields())
            {
                assertTrue(tree.has(field.name()), name + " has no field " + field.name());
                assertNotEquals("object", field.kind(), name + "." + field.name());

                //Every choice is a value that the configuration takes
                if(field.choices() != null)
                {
                    for(TunerOptions.Choice choice: field.choices())
                    {
                        ObjectNode changed = tree.deepCopy();
                        changed.set(field.name(), choice.value());
                        TunerConfigurationJson.parse(changed);
                    }
                }
            }

            //Every field of the JSON except the type is described
            List<String> described = options.fields().stream().map(TunerOptions.FieldOption::name).toList();
            List<String> jsonFields = new ArrayList<>();
            tree.fieldNames().forEachRemaining(jsonFields::add);
            jsonFields.remove("type");
            assertEquals(jsonFields, described, name);
            assertTrue(options.fields().stream().filter(f -> f.name().equals("uniqueID"))
                .allMatch(TunerOptions.FieldOption::readOnly), name);
        }
    }

    @Test
    void optionsAddTypeRanges() throws Exception
    {
        TunerOptions.OptionsView airspy = TunerOptions.of(new AirspyTunerConfiguration("unit-test"), null, List.of());
        TunerOptions.FieldOption lna = field(airspy, "lnagain");
        assertEquals(AirspyTunerController.LNA_GAIN_MIN, lna.minimum());
        assertEquals(AirspyTunerController.LNA_GAIN_MAX, lna.maximum());

        //A single RSP tuner isn't offered the dual tuner rates
        TunerOptions.OptionsView rsp = TunerOptions.of(new Rsp1aTunerConfiguration("unit-test"), null, List.of());
        List<String> rates = field(rsp, "sampleRate").choices().stream().map(c -> c.value().asText()).toList();
        assertEquals(RspSampleRate.SINGLE_TUNER_SAMPLE_RATES.size(), rates.size());
        assertFalse(rates.contains("UNDEFINED"));
        assertFalse(rates.contains("DUO_RATE_2_000"));
        assertEquals(20, field(rsp, "basebandGainReduction").minimum());

        //Legacy gain setters of the RTL tuner configurations aren't fields
        TunerOptions.OptionsView e4k = TunerOptions.of(new E4KTunerConfiguration("unit-test"), null, List.of());
        assertTrue(e4k.fields().stream().noneMatch(f -> f.name().equals("masterGain")));
        assertEquals(RTL2832TunerController.E4K_IF_GAIN_MAXIMUM, field(e4k, "ifgainDb").maximum());
    }

    @Test
    void bladeRfSampleFormatsFollowTheDevice()
    {
        //Without a device, 8-bit samples aren't known to be supported
        BladeRfTunerController controller = new BladeRfTunerController(1, "1", new ITunerErrorListener()
        {
            @Override
            public void setErrorMessage(String errorMessage)
            {
            }

            @Override
            public void tunerRemoved()
            {
            }
        });
        TunerOptions.OptionsView options = TunerOptions.of(new BladeRfTunerConfiguration("unit-test"), controller,
            List.of());
        List<String> formats = field(options, "sampleFormat").choices().stream()
            .map(choice -> choice.value().asText()).toList();
        assertEquals(List.of(BladeRfSampleFormat.AUTO.name(), BladeRfSampleFormat.SC16.name()), formats);
    }

    private static TunerOptions.FieldOption field(TunerOptions.OptionsView options, String name)
    {
        return options.fields().stream().filter(f -> f.name().equals(name)).findFirst().orElseThrow();
    }
}
