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

package io.github.dsheirer.gui.playlist.channel;

import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.playlist.PlaylistManager;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.source.tuner.manager.TunerManager;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Provides access to channel configuration editors for various decoder types.
 */
public class ChannelConfigurationEditorFactory
{
    private final static Logger mLog = LoggerFactory.getLogger(ChannelConfigurationEditorFactory.class);
    private static List<DecoderType> mLoggedUnrecognizedTypes = new ArrayList<>();

    /**
     * Constructs an editor for the specified decoder type
     * @param decoderType to create
     * @param playlistManager for the editor
     * @param tunerManager for tuners
     * @param settings for preferences
     * @param filterProcessor to be notified to clear and restore any applied filters.
     * @return constructed editor
     */
    public static ChannelConfigurationEditor getEditor(DecoderType decoderType, PlaylistManager playlistManager,
                                                       TunerManager tunerManager, Settings settings,
                                                       IFilterProcessor filterProcessor)
    {
        switch(decoderType)
        {
            case AM:
                return new AMConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            case APRS:
                return new APRSConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            case DGPS:
            case OPENSKY:
            case P25_HVD:
                return new DataChannelConfigurationEditor(decoderType, playlistManager, tunerManager, settings, filterProcessor);
            case DMR:
                return new DMRConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            case LTR_NET:
                return new LTRNetConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            case LTR:
                return new LTRConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            case M17:
                return new M17ConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            case MPT1327:
                return new MPT1327ConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            case NBFM:
                return new NBFMConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            case NXDN:
                return new NXDNConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            case PASSPORT:
                return new PassportConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            case P25_PHASE1:
                return new P25P1ConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            case P25_PHASE2:
                return new P25P2ConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            case EDACS:
                return new EDACSConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            case MOTOROLA_TYPE_II:
                return new MotorolaTypeIIConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            case TETRA:
                return new TetraConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            case YSF:
                return new YSFConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            case DPMR:
                return new DPMRConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            case DSTAR:
                return new DSTARConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            case TETRAPOL:
                return new TetrapolConfigurationEditor(playlistManager, tunerManager, settings, filterProcessor);
            default:
                if(decoderType != null && !mLoggedUnrecognizedTypes.contains(decoderType))
                {
                    mLog.warn("Can't create channel configuration editor - unrecognized decoder type: " + decoderType);
                    mLoggedUnrecognizedTypes.add(decoderType);
                }
                return null;
        }
    }
}
