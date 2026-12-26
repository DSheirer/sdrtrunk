/*
 * *****************************************************************************
 * Copyright (C) 2014-2023 Dennis Sheirer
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

package io.github.dsheirer.gui.playlist.alias.identifier;

import io.github.dsheirer.alias.id.AliasIDType;
import io.github.dsheirer.alias.id.radio.NXDNTypeDRadio;
import io.github.dsheirer.alias.id.radio.NXDNTypeDRadioRange;
import io.github.dsheirer.alias.id.radio.TetraRadio;
import io.github.dsheirer.alias.id.talkgroup.NXDNTypeDTalkgroup;
import io.github.dsheirer.alias.id.talkgroup.NXDNTypeDTalkgroupRange;
import io.github.dsheirer.alias.id.talkgroup.TetraTalkgroup;
import io.github.dsheirer.settings.Settings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Factory for creating JavaFX editors for alias identifiers
 */
public class IdentifierEditorFactory
{
    private static final Logger mLog = LoggerFactory.getLogger(IdentifierEditorFactory.class);

    public static IdentifierEditor getEditor(AliasIDType type, Settings settings)
    {
        switch(type)
        {
            case DCS:
                return new DcsEditor();
            case CALLSIGN:
                return new CallsignEditor();
            case ESN:
                return new EsnEditor();
            case LOJACK:
                return new LojackEditor();
            case NXDN_TYPE_D_RADIO_ID:
                return new NXDNTypeDEditor<NXDNTypeDRadio>("Radio");
            case NXDN_TYPE_D_RADIO_ID_RANGE:
                return new NXDNTypeDRangeEditor<NXDNTypeDRadioRange>("Radio Range");
            case NXDN_TYPE_D_TALKGROUP:
                return new NXDNTypeDEditor<NXDNTypeDTalkgroup>("Talkgroup");
            case NXDN_TYPE_D_TALKGROUP_RANGE:
                return new NXDNTypeDRangeEditor<NXDNTypeDTalkgroupRange>("Talkgroup Range");
            case P25_FULLY_QUALIFIED_RADIO_ID:
                return new P25FullyQualifiedRadioIdEditor(settings);
            case P25_FULLY_QUALIFIED_TALKGROUP:
                return new P25FullyQualifiedTalkgroupEditor(settings);
            case TETRA_RADIO_ID:
                return new TetraIdentifierEditor<TetraRadio>("Radio ID", TetraRadio::setMcc, TetraRadio::setMnc,
                    TetraRadio::setValue, TetraRadio::getValue);
            case TETRA_TALKGROUP:
                return new TetraIdentifierEditor<TetraTalkgroup>("Talkgroup", TetraTalkgroup::setMcc,
                    TetraTalkgroup::setMnc, TetraTalkgroup::setValue, TetraTalkgroup::getValue);
            case RADIO_ID:
                return new RadioIdEditor(settings);
            case RADIO_ID_RANGE:
                return new RadioIdRangeEditor(settings);
            case TALKGROUP:
            case DMR_TIMESLOT_TALKGROUP:
                return new TalkgroupEditor(settings);
            case TALKGROUP_RANGE:
                return new TalkgroupRangeEditor(settings);
            case STATUS:
                return new UserStatusEditor();
            case TONES:
                return new TonesEditor();
            case UNIT_STATUS:
                return new UnitStatusEditor();
            default:
                return new UnrecognizedIdentifierEditor();
        }
    }
}
