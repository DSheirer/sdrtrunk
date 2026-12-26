/*
 * *****************************************************************************
 * Copyright (C) 2014-2024 Dennis Sheirer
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

package io.github.dsheirer.identifier;

/**
 * Identifier whose meaning depends on the timeslot it was used on, for protocols where the same identifier value can
 * mean different things on each timeslot (e.g. the same DMR talkgroup used for different purposes on each timeslot of
 * a conventional repeater).  The protocol's message processor sets the timeslot on the identifiers of each message.
 * The timeslot doesn't change how identifiers are compared: the alias list uses it to match aliases limited to a
 * timeslot.
 */
public interface ITimeslotDependentIdentifier
{
    /**
     * Timeslot the identifier was used on, or 0 when unknown or not tied to a timeslot.
     */
    int getTimeslot();

    /**
     * Sets the timeslot the identifier was used on.
     * @param timeslot 1 or 2, or 0 when unknown or not tied to a timeslot
     */
    void setTimeslot(int timeslot);
}
