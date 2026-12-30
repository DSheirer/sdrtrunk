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
package io.github.dsheirer.module.decode.opensky.identifier;

import io.github.dsheirer.identifier.patch.PatchGroup;
import io.github.dsheirer.identifier.patch.PatchGroupIdentifier;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.opensky.message.TalkgroupSetBroadcast;
import java.util.List;

/**
 * Talkgroup set that an OpenSky call is addressed to, with the talkgroups that receive the call
 */
public class OpenSkyPatchGroup extends PatchGroupIdentifier
{
    private OpenSkyPatchGroup(PatchGroup value)
    {
        super(value);
    }

    /**
     * Creates an identifier
     * @param group that identifies the set
     * @param talkgroups in the set
     */
    public static OpenSkyPatchGroup create(int group, List<Integer> talkgroups)
    {
        PatchGroup patchGroup = new PatchGroup(new OpenSkyTalkgroupIdentifier(group));
        talkgroups.forEach(talkgroup -> patchGroup.addPatchedTalkgroup(new OpenSkyTalkgroupIdentifier(talkgroup)));
        return new OpenSkyPatchGroup(patchGroup);
    }

    /** Keep individual radio destinations distinct from talkgroups in mixed sets. */
    public static OpenSkyPatchGroup create(TalkgroupSetBroadcast set)
    {
        OpenSkyPatchGroup group = create(set.getGroup(), set.getTalkgroups());

        for(TalkgroupSetBroadcast.Radio radio : set.getRadios())
        {
            if(radio.region() <= 999 && radio.agency() <= 999 && radio.unit() <= 9999)
            {
                group.getValue().addPatchedRadio(new OpenSkyRadioIdentifier(radio.region(),
                    radio.agency() * 10000 + radio.unit(), Role.TO));
            }
        }

        return group;
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.OPENSKY;
    }
}
