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

package io.github.dsheirer.module.decode.edacs.message.provoice;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.bits.LongField;
import io.github.dsheirer.module.decode.edacs.message.EDACSMessage;

/**
 * Base EDACS ProVoice working channel message.
 *
 * A ProVoice frame is 768 bits, starting at the sync pattern (layout from DSD-FME provoice.c):
 * <ul>
 *   <li>0-31: sync pattern</li>
 *   <li>32-175: header.  Bits 64-127 are the encryption initialization vector (IV) field</li>
 *   <li>176-463: voice frames 1 and 2, interleaved</li>
 *   <li>464-479: marker</li>
 *   <li>480-767: voice frames 3 and 4, interleaved</li>
 * </ul>
 */
public abstract class EDACSProVoiceMessage extends EDACSMessage
{
    /**
     * Number of bits that the decoder reads for a frame, starting at the sync pattern.  A frame is 768 bits, or 80
     * milliseconds.  The 4 bits that follow it are read and not used.
     */
    public static final int FRAME_LENGTH = 772;

    /**
     * Voice marker value that indicates frames are not checked for a voice marker.
     */
    public static final int VOICE_MARKER_NONE = -1;
    private static final int VOICE_MARKER_MAXIMUM_BIT_ERRORS = 3;
    private static final IntField MARKER = IntField.length16(464);
    private static final LongField INITIALIZATION_VECTOR = LongField.range(64, 127);

    /**
     * Constructs an instance
     * @param message with the frame bits, starting at the sync pattern, with the polarity corrected
     * @param timestamp for the message
     */
    protected EDACSProVoiceMessage(CorrectedBinaryMessage message, long timestamp)
    {
        super(message, timestamp);
    }

    /**
     * Indicates if a frame carries voice.  A voice frame has a fixed 16-bit marker between voice frames 2 and 3
     * (DSD-FME provoice.c: "usually 2175").  The signalling frames that start a transmission also follow a sync
     * pattern but do not carry the marker, and sound as a burst of noise if they are sent to the vocoder.
     * @param frame bits, starting at the sync pattern, with the polarity corrected
     * @param voiceMarker that voice frames carry on the system, or VOICE_MARKER_NONE to treat every frame as voice
     * @return true if the frame carries voice
     */
    public static boolean isVoice(CorrectedBinaryMessage frame, int voiceMarker)
    {
        return voiceMarker == VOICE_MARKER_NONE ||
            Integer.bitCount(frame.getInt(MARKER) ^ voiceMarker) <= VOICE_MARKER_MAXIMUM_BIT_ERRORS;
    }

    /**
     * Marker field value.  On a voice frame this is the value to configure as the voice marker for the system.
     */
    public int getMarker()
    {
        return getMessage().getInt(MARKER);
    }

    /**
     * Encryption initialization vector (IV) field value.
     */
    public long getInitializationVector()
    {
        return getMessage().getLong(INITIALIZATION_VECTOR);
    }

    /**
     * Appends the marker and initialization vector field values to the builder.
     */
    protected void appendFields(StringBuilder sb)
    {
        sb.append(" MARKER:").append(String.format("%04X", getMarker()));
        sb.append(" IV:").append(String.format("%016X", getInitializationVector()));
    }
}
