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
import io.github.dsheirer.module.decode.dstar.DecodeConfigDSTAR;
import io.github.dsheirer.module.decode.dstar.DSTARDecoder;
import io.github.dsheirer.module.decode.dstar.DSTARDecoderState;
import io.github.dsheirer.module.decode.dstar.DSTARMessageFramer;
import io.github.dsheirer.module.decode.dstar.DSTARMessageProcessor;
import io.github.dsheirer.sample.Broadcaster;
import io.github.dsheirer.settings.Setting;
import java.io.File;
import java.nio.ByteBuffer;

/**
 * D-STAR viewer panel for demodulated bitstream (.bits) and channel baseband (.wav, raw I/Q) recordings
 */
public class DSTARViewer extends RecordingViewer
{
    /**
     * Constructs an instance
     */
    public DSTARViewer()
    {
        super("D-STAR", Setting.VIEWER_DSTAR_LAST_DIRECTORY);
    }

    @Override
    protected RecordingProcessor createProcessor(File file)
    {
        return new Processor(file);
    }

    /**
     * D-STAR recording processor
     */
    static class Processor extends RecordingProcessor
    {
        private final DSTARDecoderState mDecoderState = new DSTARDecoderState();
        private final DSTARMessageFramer mMessageFramer;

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

            DSTARMessageProcessor messageProcessor = new DSTARMessageProcessor();
            messageProcessor.setMessageListener(this::receive);
            mMessageFramer = new DSTARMessageFramer(messageProcessor);
            mMessageFramer.setTimestamp(getStartTimestamp());
        }

        @Override
        public Decoder createDecoder()
        {
            return new DSTARDecoder(new DecodeConfigDSTAR());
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
                    mMessageFramer.processWithHardSyncDetection(((value >> x) & 1) == 1);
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
