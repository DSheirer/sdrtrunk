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

package io.github.dsheirer.source.tuner.manager;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.source.tuner.TunerClass;
import io.github.dsheirer.source.tuner.configuration.DisabledTuner;
import io.github.dsheirer.source.tuner.configuration.TunerConfigurationState;
import io.github.dsheirer.source.tuner.network.NetworkTunerConfiguration;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests that network tuners are restored to their previous enabled or disabled state at startup.
 */
public class NetworkTunerDiscoveryTest
{
    @TempDir
    Path mTempDir;
    private Settings mSettings;
    private ServerSocket mServerSocket;
    private NetworkTunerConfiguration mConfiguration;
    private TunerManager mTunerManager;

    @BeforeEach
    void setUp() throws IOException
    {
        mSettings = new Settings();
        mSettings.getDirectorySettings().setDirectoryApplicationRoot(mTempDir);
        mServerSocket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
        mServerSocket.setSoTimeout(5000);
        mConfiguration = NetworkTunerConfiguration.create();
        mConfiguration.setHost(mServerSocket.getInetAddress().getHostAddress());
        mConfiguration.setPort((short)mServerSocket.getLocalPort());
    }

    @AfterEach
    void tearDown() throws IOException
    {
        mTunerManager.getDiscoveredTunerModel().releaseDiscoveredTuners();
        mServerSocket.close();
        //Reset through another instance so that a pending configuration save still goes to the temporary directory
        new Settings().getDirectorySettings().resetDirectoryApplicationRoot();
    }

    /**
     * Discovers the network tuner from a tuner configuration file with the disabled tuners.
     */
    private DiscoveredTuner discover(List<DisabledTuner> disabledTuners) throws IOException
    {
        TunerConfigurationState state = new TunerConfigurationState();
        state.setTunerConfigurations(List.of(mConfiguration));
        state.setDisabledTuners(disabledTuners);
        Path configuration = mSettings.getDirectorySettings().getDirectoryConfiguration();
        new ObjectMapper().writeValue(configuration.resolve("tuner_configuration.json").toFile(), state);

        mTunerManager = new TunerManager(mSettings);
        mTunerManager.discoverNetworkTuners();
        DiscoveredTuner tuner = mTunerManager.getDiscoveredTunerModel().getDiscoveredTuner(0);
        assertNotNull(tuner);
        return tuner;
    }

    @Test
    void enabledTunerConnectsAtStartup() throws IOException
    {
        DiscoveredTuner tuner = discover(List.of());
        assertTrue(tuner.isEnabled());
        assertEquals(TunerStatus.ENABLED, tuner.getTunerStatus());
        assertTrue(tuner.hasTuner());

        try(Socket socket = mServerSocket.accept())
        {
            assertTrue(socket.isConnected());
        }
    }

    @Test
    void disabledTunerStaysDisabledAtStartup() throws IOException
    {
        String id = new DiscoveredNetworkTuner(mSettings, mConfiguration).getId();
        DiscoveredTuner tuner = discover(List.of(new DisabledTuner(TunerClass.NETWORK_TUNER, id)));
        assertFalse(tuner.isEnabled());
        assertEquals(TunerStatus.DISABLED, tuner.getTunerStatus());
        assertFalse(tuner.hasTuner());
    }
}
