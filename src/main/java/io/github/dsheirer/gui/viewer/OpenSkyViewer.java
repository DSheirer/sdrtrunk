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
import io.github.dsheirer.module.decode.opensky.OpenSkyBitstreamFramer;
import io.github.dsheirer.module.decode.opensky.OpenSkyDecoder;
import io.github.dsheirer.module.decode.opensky.OpenSkyDecoderState;
import io.github.dsheirer.sample.Broadcaster;
import io.github.dsheirer.settings.Setting;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * OpenSky viewer panel for demodulated bitstream (.bits) and channel baseband (.wav, raw I/Q) recordings, with a message
 * for each slot
 */
public class OpenSkyViewer extends RecordingViewer
{
    /**
     * Constructs an instance
     */
    public OpenSkyViewer()
    {
        super("OpenSky", Setting.VIEWER_OPENSKY_LAST_DIRECTORY, 1, 2, 3, 4);
    }

    @Override
    protected RecordingProcessor createProcessor(File file)
    {
        return new Processor(file);
    }

    /**
     * OpenSky recording processor
     */
    static class Processor extends RecordingProcessor
    {
        private final List<OpenSkyDecoderState> mDecoderStates = new ArrayList<>();
        private final OpenSkyBitstreamFramer mFramer;

        /**
         * Constructs an instance
         * @param file to process
         */
        Processor(File file)
        {
            super(file, ChannelStateTracker.multiChannel(1, 2, 3, 4));

            for(int timeslot = 1; timeslot <= 4; timeslot++)
            {
                OpenSkyDecoderState decoderState = new OpenSkyDecoderState(timeslot);
                Broadcaster<DecoderStateEvent> broadcaster = new Broadcaster<>();
                decoderState.setDuplicateEventDetector(getDuplicateEventDetector());
                decoderState.setDecoderStateListener(broadcaster);
                broadcaster.addListener(getMessagePackager()::add);
                broadcaster.addListener(getChannelStateTracker());
                decoderState.addDecodeEventListener(getMessagePackager()::add);
                mDecoderStates.add(decoderState);
            }

            mFramer = new OpenSkyBitstreamFramer(this::receive, getStartTimestamp());
        }

        @Override
        public Decoder createDecoder()
        {
            return new OpenSkyDecoder();
        }

        @Override
        protected void start()
        {
            mDecoderStates.forEach(OpenSkyDecoderState::start);
        }

        @Override
        protected void processBitstream(ByteBuffer buffer)
        {
            processDibits(buffer, mFramer::receive);
        }

        @Override
        protected void dispatch(IMessage message)
        {
            mDecoderStates.forEach(state -> state.receive(message));
        }
    }
}
