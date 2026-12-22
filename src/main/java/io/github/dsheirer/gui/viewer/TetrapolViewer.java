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

package io.github.dsheirer.gui.viewer;

import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.Decoder;
import io.github.dsheirer.module.decode.tetrapol.DecodeConfigTetrapol;
import io.github.dsheirer.module.decode.tetrapol.TetrapolBitStreamFramer;
import io.github.dsheirer.module.decode.tetrapol.TetrapolDecoder;
import io.github.dsheirer.module.decode.tetrapol.TetrapolDecoderState;
import io.github.dsheirer.sample.Broadcaster;
import io.github.dsheirer.settings.Setting;
import java.io.File;
import java.nio.ByteBuffer;

/**
 * TETRAPOL viewer panel for demodulated bitstream (.bits) and channel baseband (.wav, raw I/Q) recordings
 */
public class TetrapolViewer extends RecordingViewer
{
    /**
     * Constructs an instance
     */
    public TetrapolViewer()
    {
        super("TETRAPOL", Setting.VIEWER_TETRAPOL_LAST_DIRECTORY);
    }

    @Override
    protected RecordingProcessor createProcessor(File file)
    {
        return new Processor(file);
    }

    /**
     * TETRAPOL recording processor
     */
    static class Processor extends RecordingProcessor
    {
        private final TetrapolDecoderState mDecoderState = new TetrapolDecoderState();
        private final TetrapolBitStreamFramer mBitStreamFramer;

        /**
         * Constructs an instance
         * @param file to process
         */
        Processor(File file)
        {
            super(file, ChannelStateTracker.singleChannel());
            Broadcaster<DecoderStateEvent> broadcaster = new Broadcaster<>();
            mDecoderState.setDuplicateEventDetector(getDuplicateEventDetector());
            mDecoderState.setDecoderStateListener(broadcaster);
            broadcaster.addListener(getMessagePackager()::add);
            broadcaster.addListener(getChannelStateTracker());
            mDecoderState.addDecodeEventListener(getMessagePackager()::add);

            mBitStreamFramer = new TetrapolBitStreamFramer(new DecodeConfigTetrapol());
            mBitStreamFramer.setMessageListener(this::receive);
            mBitStreamFramer.setStartTimestamp(getStartTimestamp());
            mBitStreamFramer.setFrequency(getFrequency());
        }

        @Override
        public Decoder createDecoder()
        {
            return new TetrapolDecoder(new DecodeConfigTetrapol());
        }

        @Override
        protected void start()
        {
            mDecoderState.start();
        }

        @Override
        protected void processBitstream(ByteBuffer buffer)
        {
            for(byte value : buffer.array())
            {
                for(int x = 7; x >= 0; x--)
                {
                    mBitStreamFramer.process(((value >> x) & 1) == 1);
                    bitsProcessed(1);
                }
            }
        }

        @Override
        protected void dispatch(IMessage message)
        {
            mDecoderState.receive(message);
        }
    }
}
