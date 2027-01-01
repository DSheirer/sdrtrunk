/*
 * *****************************************************************************
 * Copyright (C) 2014-2027 Dennis Sheirer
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
package io.github.dsheirer.module.decode.opensky.message;

import java.util.EnumSet;
import java.util.Set;

/**
 * Subtype in the body of an alert request, alert received or alert acknowledge message.  The meanings are candidates,
 * since these messages haven't been observed in recordings.
 */
public enum AlertSubtype
{
    TEXT(0x01, ServiceType.ALERT_REQUEST, ServiceType.ALERT_RECEIVED),
    RADIO_INHIBIT(0x06, ServiceType.ALERT_RECEIVED),
    RADIO_UNINHIBIT(0x07, ServiceType.ALERT_RECEIVED),
    REMOTE_UNIT_MONITOR(0x08, ServiceType.ALERT_RECEIVED),
    //The alias may be for a call.  This is the least certain of the meanings.
    POSSIBLE_CALL_ALIAS(0x0E, ServiceType.ALERT_RECEIVED),
    EXTENDED_ACKNOWLEDGE(0x11, ServiceType.ALERT_ACKNOWLEDGE),
    UNKNOWN(-1);

    private final int mValue;
    private final Set<ServiceType> mServiceTypes = EnumSet.noneOf(ServiceType.class);

    AlertSubtype(int value, ServiceType... serviceTypes)
    {
        mValue = value;
        mServiceTypes.addAll(Set.of(serviceTypes));
    }

    /**
     * Subtype for a code.  The meaning of a code depends on the type of message.
     */
    static AlertSubtype fromValue(ServiceType type, int value)
    {
        for(AlertSubtype subtype: values())
        {
            if(subtype.mValue == value && subtype.mServiceTypes.contains(type))
            {
                return subtype;
            }
        }

        return UNKNOWN;
    }
}
