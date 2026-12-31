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
package io.github.dsheirer.module.decode.opensky.message;

/**
 * Status in an alert progress or alert result message.  The meanings are candidates, since these messages haven't been
 * observed in recordings.
 */
public enum AlertStatus
{
    DELIVERING,
    BUSY,
    DESTINATION_DOWN,
    NOT_REGISTERED,
    UNKNOWN_MESSAGE,
    DELIVERED,
    UNREACHABLE,
    PARTIAL,
    IGNORED,
    UNKNOWN;

    private static final AlertStatus[] PROGRESS = {DELIVERING, BUSY, DESTINATION_DOWN, NOT_REGISTERED, UNKNOWN_MESSAGE};
    private static final AlertStatus[] RESULT = {DELIVERED, BUSY, UNKNOWN_MESSAGE, NOT_REGISTERED, UNREACHABLE, PARTIAL,
        IGNORED};

    /**
     * Status for a code.  The two message types use different codes.
     */
    static AlertStatus fromValue(ServiceType type, int value)
    {
        AlertStatus[] statuses = type == ServiceType.ALERT_PROGRESS ? PROGRESS : RESULT;
        return value >= 0 && value < statuses.length ? statuses[value] : UNKNOWN;
    }
}
