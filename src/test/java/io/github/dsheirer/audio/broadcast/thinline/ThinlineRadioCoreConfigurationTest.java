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

package io.github.dsheirer.audio.broadcast.thinline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.dataformat.xml.JacksonXmlModule;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import io.github.dsheirer.audio.broadcast.BroadcastConfiguration;
import org.junit.jupiter.api.Test;

class ThinlineRadioCoreConfigurationTest
{
    private static XmlMapper mapper()
    {
        JacksonXmlModule xmlModule = new JacksonXmlModule();
        xmlModule.setDefaultUseWrapper(false);
        XmlMapper mapper = new XmlMapper(xmlModule);
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        return mapper;
    }

    private static ThinlineRadioCoreConfiguration configuration()
    {
        ThinlineRadioCoreConfiguration configuration = new ThinlineRadioCoreConfiguration();
        configuration.setName("Core");
        configuration.setHost("https://radio.example.com/api/call-upload");
        configuration.setApiKey("site-key");
        configuration.setSiteHealth(true);
        configuration.setAlertControl(false);
        configuration.setAlertUploader(false);
        return configuration;
    }

    private static void assertSiteHealth(ThinlineRadioCoreConfiguration configuration)
    {
        assertEquals("https://radio.example.com/api/call-upload", configuration.getHost());
        assertEquals("site-key", configuration.getApiKey());
        assertTrue(configuration.isSiteHealth());
        assertTrue(configuration.isAlertTuner());
        assertFalse(configuration.isAlertControl());
        assertTrue(configuration.isAlertOverflow());
        assertTrue(configuration.isAlertOffline());
        assertFalse(configuration.isAlertUploader());
    }

    @Test
    void siteHealthIsOffAndAlertsAreOnByDefault()
    {
        ThinlineRadioCoreConfiguration configuration = new ThinlineRadioCoreConfiguration();
        assertFalse(configuration.isSiteHealth());
        assertTrue(configuration.isAlertTuner());
        assertTrue(configuration.isAlertControl());
        assertTrue(configuration.isAlertOverflow());
        assertTrue(configuration.isAlertOffline());
        assertTrue(configuration.isAlertUploader());
    }

    @Test
    void siteHealthSavesAndLoads() throws Exception
    {
        String xml = mapper().writeValueAsString(configuration());
        assertTrue(xml.contains("site_health=\"true\""), xml);

        BroadcastConfiguration read = mapper().readValue(xml, BroadcastConfiguration.class);
        assertSiteHealth(assertInstanceOf(ThinlineRadioCoreConfiguration.class, read));
    }

    @Test
    void copyKeepsSiteHealth()
    {
        assertSiteHealth((ThinlineRadioCoreConfiguration)configuration().copyOf());
    }

    @Test
    void serverAndSocketUrls()
    {
        assertEquals("https://radio.example.com",
            ThinlineRadioHealthReporter.serverUrl(" https://radio.example.com/api/call-upload "));
        assertEquals("http://10.0.0.5:3000", ThinlineRadioHealthReporter.serverUrl("http://10.0.0.5:3000//"));
        assertNull(ThinlineRadioHealthReporter.serverUrl("radio.example.com"));
        assertNull(ThinlineRadioHealthReporter.serverUrl(" "));
        assertEquals("wss://radio.example.com/api/sdrtrunk",
            ThinlineRadioHealthReporter.socketUrl("https://radio.example.com"));
        assertEquals("ws://10.0.0.5:3000/api/sdrtrunk", ThinlineRadioHealthReporter.socketUrl("http://10.0.0.5:3000"));
    }
}
