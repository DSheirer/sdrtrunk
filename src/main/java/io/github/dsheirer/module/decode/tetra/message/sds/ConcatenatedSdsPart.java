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


package io.github.dsheirer.module.decode.tetra.message.sds;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import java.util.List;

/**
 * One part of a concatenated SDS message: either concatenation of SDS-TL messages (EN 300 392-2 clause 29.5.14,
 * protocol identifiers 0x0C and 0x8C) or a concatenated text message using the user data header (clause 29.5.10,
 * protocol identifier 0x8A).
 */
public interface ConcatenatedSdsPart
{
    /**
     * Indicates if the part has a valid concatenation header
     */
    boolean isConcatenationPart();

    /**
     * Identifies the concatenated message across its parts (the sender and recipient are added by the reassembler)
     */
    String getConcatenationKey();

    /**
     * Number of parts in the concatenated message
     */
    int getPartCount();

    /**
     * Position of this part in the concatenated message, 1 to the part count
     */
    int getPartNumber();

    /**
     * User data of this part, without the concatenation header
     */
    CorrectedBinaryMessage getPartData();

    /**
     * Assembles the message from all of its parts.  Called on part number 1.
     * @param parts in part number order
     * @param context for the assembled message
     * @return assembled SDS content
     */
    SdsMessage assemble(List<ConcatenatedSdsPart> parts, TetraContext context);

    /**
     * Concatenates the part data in order
     */
    static CorrectedBinaryMessage join(List<ConcatenatedSdsPart> parts)
    {
        int size = 0;

        for(ConcatenatedSdsPart part : parts)
        {
            size += part.getPartData().size();
        }

        CorrectedBinaryMessage joined = new CorrectedBinaryMessage(size);
        int offset = 0;

        for(ConcatenatedSdsPart part : parts)
        {
            CorrectedBinaryMessage data = part.getPartData();

            for(int x = data.nextSetBit(0); x >= 0 && x < data.size(); x = data.nextSetBit(x + 1))
            {
                joined.set(offset + x);
            }

            offset += data.size();
        }

        return joined;
    }

    /**
     * Creates the SDS content for an assembled payload with the protocol identifier.  Payload protocols that use
     * SDS-TL carry the SDS-TRANSFER user data directly after the protocol identifier (clause 29.5.14.12), so a
     * minimal SDS-TRANSFER header (no storage/forwarding, message reference 0) is added for parsing.
     */
    static SdsMessage create(int protocol, CorrectedBinaryMessage payload, TetraContext context)
    {
        int header = protocol >= 0x80 ? 16 : 0;
        CorrectedBinaryMessage bits = new CorrectedBinaryMessage(8 + header + payload.size());

        for(int x = 0; x < 8; x++)
        {
            if(((protocol >> (7 - x)) & 1) == 1)
            {
                bits.set(x);
            }
        }

        int offset = 8 + header;

        for(int x = payload.nextSetBit(0); x >= 0 && x < payload.size(); x = payload.nextSetBit(x + 1))
        {
            bits.set(offset + x);
        }

        return SdsMessageFactory.create(bits, 3, context);
    }
}
