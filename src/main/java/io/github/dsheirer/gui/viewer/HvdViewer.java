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
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.Decoder;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import io.github.dsheirer.module.decode.p25.hvd.DecodeConfigP25HVD;
import io.github.dsheirer.module.decode.p25.hvd.HvdBitstreamFramer;
import io.github.dsheirer.module.decode.p25.hvd.HvdDecoder;
import io.github.dsheirer.module.decode.p25.hvd.HvdDecoderState;
import io.github.dsheirer.sample.Broadcaster;
import io.github.dsheirer.settings.Setting;
import java.io.File;
import java.nio.ByteBuffer;

/**
 * P25 HVD viewer panel for demodulated bitstream (.bits) and channel baseband (.wav, raw I/Q) recordings, with a message
 * for each of the four blocks in a frame
 */
public class HvdViewer extends RecordingViewer
{
    /**
     * Constructs an instance
     */
    public HvdViewer()
    {
        super("P25 HVD", Setting.VIEWER_P25_HVD_LAST_DIRECTORY);
    }

    @Override
    protected RecordingProcessor createProcessor(File file)
    {
        return new Processor(file);
    }

    /**
     * P25 HVD recording processor
     */
    static class Processor extends RecordingProcessor
    {
        private final HvdDecoderState mDecoderState;
        private final HvdBitstreamFramer mFramer;

        /**
         * Constructs an instance
         * @param file to process
         */
        Processor(File file)
        {
            //The slots share the state of a single timeslot channel
            super(file, ChannelStateTracker.singleChannel());
            Channel channel = new Channel("Empty");
            channel.setDecodeConfiguration(new DecodeConfigP25HVD());
            P25TrafficChannelManager trafficChannelManager = new P25TrafficChannelManager(channel);
            trafficChannelManager.addDecodeEventListener(getMessagePackager()::add);
            mDecoderState = new HvdDecoderState(trafficChannelManager);
            Broadcaster<DecoderStateEvent> broadcaster = new Broadcaster<>();
            mDecoderState.setDuplicateEventDetector(getDuplicateEventDetector());
            mDecoderState.setDecoderStateListener(broadcaster);
            broadcaster.addListener(getMessagePackager()::add);
            broadcaster.addListener(getChannelStateTracker());
            mDecoderState.addDecodeEventListener(getMessagePackager()::add);
            mFramer = new HvdBitstreamFramer(this::receive, getStartTimestamp());
        }

        @Override
        public Decoder createDecoder()
        {
            return new HvdDecoder();
        }

        @Override
        protected void start()
        {
            mDecoderState.start();
        }

        @Override
        protected void processBitstream(ByteBuffer buffer)
        {
            processDibits(buffer, mFramer::receive);
        }

        @Override
        protected void dispatch(IMessage message)
        {
            mDecoderState.receive(message);
        }
    }
}
