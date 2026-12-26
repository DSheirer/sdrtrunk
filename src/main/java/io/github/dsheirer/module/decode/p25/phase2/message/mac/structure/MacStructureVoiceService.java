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

package io.github.dsheirer.module.decode.p25.phase2.message.mac.structure;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.p25.IServiceOptionsProvider;
import io.github.dsheirer.module.decode.p25.reference.VoiceServiceOptions;

/**
 * Voice service mac structure - for opcodes that start with Voice Service Options.
 */
public abstract class MacStructureVoiceService extends MacStructure implements IServiceOptionsProvider
{
    private static final IntField SERVICE_OPTIONS = IntField.length8(OCTET_2_BIT_8);
    /**
     * Service options in octet 3, for the messages that carry Reserved and Length in octet 2.
     */
    protected static final IntField SERVICE_OPTIONS_OCTET_3 = IntField.length8(OCTET_3_BIT_16);
    private VoiceServiceOptions mServiceOptions;

    /**
     * Constructs the message
     *
     * @param message containing the message bits
     * @param offset into the message for this structure
     */
    public MacStructureVoiceService(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    /**
     * Field that holds the service options: octet 2, unless the message carries Reserved and Length there.
     */
    protected IntField getServiceOptionsField()
    {
        return SERVICE_OPTIONS;
    }

    /**
     * Voice service options
     */
    public VoiceServiceOptions getServiceOptions()
    {
        if(mServiceOptions == null)
        {
            mServiceOptions = new VoiceServiceOptions(getInt(getServiceOptionsField()));
        }

        return mServiceOptions;
    }
}
