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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.dsheirer.web.api.JsonMergePatch;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests JSON merge patch with the RFC 7386 examples and the type replacement rule.
 */
public class JsonMergePatchTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static JsonNode json(String text) throws Exception
    {
        return MAPPER.readTree(text.replace('\'', '"'));
    }

    private static void check(String target, String patch, String expected) throws Exception
    {
        assertEquals(json(expected), JsonMergePatch.apply(json(target), json(patch)), target + " + " + patch);
    }

    @Test
    void rfcExamples() throws Exception
    {
        check("{'a':'b'}", "{'a':'c'}", "{'a':'c'}");
        check("{'a':'b'}", "{'b':'c'}", "{'a':'b','b':'c'}");
        check("{'a':'b'}", "{'a':null}", "{}");
        check("{'a':'b','b':'c'}", "{'a':null}", "{'b':'c'}");
        check("{'a':['b']}", "{'a':'c'}", "{'a':'c'}");
        check("{'a':'c'}", "{'a':['b']}", "{'a':['b']}");
        check("{'a':{'b':'c'}}", "{'a':{'b':'d','c':null}}", "{'a':{'b':'d'}}");
        check("{'a':[{'b':'c'}]}", "{'a':[1]}", "{'a':[1]}");
        check("{'e':null}", "{'a':1}", "{'e':null,'a':1}");
        check("[1,2]", "{'a':'b','c':null}", "{'a':'b'}");
        check("{}", "{'a':{'bb':{'ccc':null}}}", "{'a':{'bb':{}}}");
    }

    @Test
    void differentTypeReplaces() throws Exception
    {
        check("{'decode':{'type':'nbfm','bandwidth':'BW_12_5'}}", "{'decode':{'type':'p25'}}",
            "{'decode':{'type':'p25'}}");
        check("{'decode':{'type':'nbfm','bandwidth':'BW_12_5'}}", "{'decode':{'type':'nbfm','squelch':1}}",
            "{'decode':{'type':'nbfm','bandwidth':'BW_12_5','squelch':1}}");
        check("{'decode':{'type':'nbfm','bandwidth':'BW_12_5'}}", "{'decode':{'squelch':1}}",
            "{'decode':{'type':'nbfm','bandwidth':'BW_12_5','squelch':1}}");
    }

    @Test
    void recordRoundTrip() throws Exception
    {
        record Sample(String name, Integer count, JsonNode nested) {}
        Sample patched = JsonMergePatch.apply(new Sample("a", 1, json("{'x':1}")), json("{'count':null,'nested':{'y':2}}"));
        assertEquals(new Sample("a", null, json("{'x':1,'y':2}")), patched);
    }
}
