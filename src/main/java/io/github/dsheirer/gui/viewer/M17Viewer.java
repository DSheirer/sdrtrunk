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
import io.github.dsheirer.module.decode.m17.DecodeConfigM17;
import io.github.dsheirer.module.decode.m17.M17Decoder;
import io.github.dsheirer.module.decode.m17.M17DecoderState;
import io.github.dsheirer.module.decode.m17.M17MessageFramer;
import io.github.dsheirer.module.decode.m17.M17MessageProcessor;
import io.github.dsheirer.sample.Broadcaster;
import io.github.dsheirer.settings.Setting;
import java.io.File;
import java.nio.ByteBuffer;

/**
 * M17 viewer panel for demodulated bitstream (.bits) and channel baseband (.wav, raw I/Q) recordings
 */
public class M17Viewer extends RecordingViewer
{
    /**
     * Constructs an instance
     */
    public M17Viewer()
    {
        super("M17", Setting.VIEWER_M17_LAST_DIRECTORY);
    }

    @Override
    protected RecordingProcessor createProcessor(File file)
    {
        return new Processor(file);
    }

    /**
     * M17 recording processor
     */
    static class Processor extends RecordingProcessor
    {
        private final M17DecoderState mDecoderState = new M17DecoderState();
        private final M17MessageFramer mMessageFramer;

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

            M17MessageProcessor messageProcessor = new M17MessageProcessor();
            messageProcessor.setMessageListener(this::receive);
            mMessageFramer = new M17MessageFramer(messageProcessor);
            mMessageFramer.setTimestamp(getStartTimestamp());
        }

        @Override
        public Decoder createDecoder()
        {
            return new M17Decoder(new DecodeConfigM17());
        }

        @Override
        protected void start()
        {
            mDecoderState.start();
        }

        @Override
        protected void processBitstream(ByteBuffer buffer)
        {
            processDibits(buffer, mMessageFramer::processWithHardSyncDetection);
        }

        @Override
        protected void dispatch(IMessage message)
        {
            mDecoderState.receive(message);
        }
    }
}
