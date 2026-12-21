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

package io.github.dsheirer.module.decode.tetrapol.message.tsdu;

/**
 * KEY_REFERENCE information element utility (PAS 0001-3-2 5.3): key type (high nibble) and key index (low nibble).
 * Key index 0 indicates a clear (unencrypted) call.
 */
public class KeyReference
{
    private KeyReference()
    {
    }

    /**
     * Indicates if the key reference value indicates an encrypted call.
     */
    public static boolean isEncrypted(int value)
    {
        return (value & 0x0F) != 0;
    }

    /**
     * Formats the key reference value
     */
    public static String format(int value)
    {
        int type = (value >> 4) & 0x0F;
        int index = value & 0x0F;

        if(index == 0)
        {
            return "CLEAR";
        }

        String typeLabel = switch(type)
        {
            case 0 -> "RNK";
            case 1 -> "RNK+";
            case 2 -> "FRNK";
            case 3 -> "NNK";
            case 4 -> "FNNK";
            case 5 -> "FAK";
            case 15 -> "ESC";
            default -> "TYPE " + type;
        };

        String indexLabel = switch(index)
        {
            case 14 -> "TKK";
            case 15 -> "KEY SUPPLIED";
            default -> String.valueOf(index);
        };

        return "ENCRYPTED KEY:" + typeLabel + "/" + indexLabel;
    }

    /**
     * Formats the 2-bit activation mode hook value
     */
    public static String formatHook(int hook)
    {
        return switch(hook)
        {
            case 0 -> "OPEN";
            case 1 -> "INTERNAL";
            case 2 -> "BROADCAST";
            default -> "EXTERNAL";
        };
    }

    /**
     * Formats the 2-bit activation mode type value
     */
    public static String formatActivationType(int type)
    {
        return switch(type)
        {
            case 0 -> "WITHOUT TONE";
            case 1 -> "WITH TONE";
            case 2 -> "RING";
            default -> "RESERVED";
        };
    }
}
