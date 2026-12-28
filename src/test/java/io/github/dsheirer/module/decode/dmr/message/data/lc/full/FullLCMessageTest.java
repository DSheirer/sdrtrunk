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
package io.github.dsheirer.module.decode.dmr.message.data.lc.full;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.dmr.message.data.lc.full.motorola.MotorolaGroupVoiceChannelUser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JUnit tests for the full link control Protect Flag (PF), TS 102 361-1 9.3.10 / Table 9.25.
 */
public class FullLCMessageTest
{
    /**
     * A clear Motorola group voice link control with PF set is not described as encrypted.
     */
    @Test
    public void protectFlagIsNotShownAsEncryption()
    {
        //PF set, FLCO 0, FID 0x10 (Capacity Plus), service options clear
        MotorolaGroupVoiceChannelUser lc = new MotorolaGroupVoiceChannelUser(
            CorrectedBinaryMessage.loadHex("801000000000000000000000"), 0, 1);
        assertTrue(lc.isProtectFlagSet(), "PF set");
        assertFalse(lc.getServiceOptions().isEncrypted(), "Service options clear");
        assertFalse(lc.toString().contains("ENCRYPTED"), "Clear call with PF set is not shown as encrypted");
        assertTrue(lc.toString().contains("PROTECT-FLAG"), "PF is shown");
    }

    /**
     * The service options encryption bit is still shown as encrypted when PF is clear.
     */
    @Test
    public void serviceOptionsEncryptionIsStillShown()
    {
        MotorolaGroupVoiceChannelUser lc = new MotorolaGroupVoiceChannelUser(
            CorrectedBinaryMessage.loadHex("001040000000000000000000"), 0, 1);
        assertFalse(lc.isProtectFlagSet(), "PF clear");
        assertTrue(lc.toString().contains("ENCRYPTED"), "Service options encryption is shown");
        assertFalse(lc.toString().contains("PROTECT-FLAG"), "PF is not shown");
    }
}
