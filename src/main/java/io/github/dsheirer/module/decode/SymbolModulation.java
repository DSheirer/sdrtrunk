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
package io.github.dsheirer.module.decode;

/**
 * Modulation parameters of a decoder's symbols, for the modulation analysis display.
 * @param symbolRate in symbols per second
 * @param outerDeviation frequency deviation of the outer (+/-3) symbols as transmitted by the protocol, in Hertz.  The
 * inner (+/-1) symbols are a third of it.
 * @param differential true for differential phase modulation (P25 LSM and Phase 2 H-DQPSK, TETRA), where the decoder
 * provides the complex samples for the I/Q trajectory, or false for frequency modulation (C4FM, 4FSK).
 */
public record SymbolModulation(double symbolRate, double outerDeviation, boolean differential)
{
}
