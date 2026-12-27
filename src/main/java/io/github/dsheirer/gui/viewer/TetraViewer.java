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
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.Decoder;
import io.github.dsheirer.module.decode.tetra.DecodeConfigTetra;
import io.github.dsheirer.module.decode.tetra.TetraDecoder;
import io.github.dsheirer.module.decode.tetra.TetraDecoderState;
import io.github.dsheirer.module.decode.tetra.TetraMessageProcessor;
import io.github.dsheirer.module.decode.tetra.TetraNetworkState;
import io.github.dsheirer.module.decode.tetra.phy.TetraBitStreamFramer;
import io.github.dsheirer.module.decode.tetra.phy.TetraMessageFramer;
import io.github.dsheirer.module.decode.tetra.phy.TetraMode;
import io.github.dsheirer.sample.Broadcaster;
import io.github.dsheirer.settings.Setting;
import java.io.File;
import java.nio.ByteBuffer;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;

/**
 * TETRA viewer panel for demodulated bitstream (.bits) and channel baseband (.wav, raw I/Q) recordings, with a filter for
 * each of the four timeslots
 */
public class TetraViewer extends RecordingViewer
{
    private static final int TIMESLOT_COUNT = 4;
    private ComboBox<TetraMode> mModeComboBox;

    /**
     * Constructs an instance
     */
    public TetraViewer()
    {
        super("TETRA", Setting.VIEWER_TETRA_LAST_DIRECTORY, 1, 2, 3, 4);
        addSettings(new Label("Mode:"), getModeComboBox());
    }

    @Override
    protected RecordingProcessor createProcessor(File file)
    {
        return new Processor(file, getModeComboBox().getValue());
    }

    /**
     * Selects the operating mode that the recording was made with
     */
    private ComboBox<TetraMode> getModeComboBox()
    {
        if(mModeComboBox == null)
        {
            mModeComboBox = new ComboBox<>();
            mModeComboBox.getItems().addAll(TetraMode.values());
            mModeComboBox.setValue(TetraMode.TMO);
        }

        return mModeComboBox;
    }

    /**
     * TETRA recording processor
     */
    static class Processor extends RecordingProcessor
    {
        private final TetraMode mMode;
        private final TetraBitStreamFramer mBitStreamFramer;
        private final TetraDecoderState[] mDecoderStates = new TetraDecoderState[TIMESLOT_COUNT];

        /**
         * Constructs an instance
         * @param file to process
         * @param mode of the recording
         */
        Processor(File file, TetraMode mode)
        {
            super(file, ChannelStateTracker.multiChannel(1, 2, 3, 4));
            mMode = mode;
            TetraMessageFramer messageFramer = new TetraMessageFramer();
            messageFramer.setMode(mode);
            TetraMessageProcessor messageProcessor = new TetraMessageProcessor(messageFramer);
            messageFramer.setListener(messageProcessor);
            messageProcessor.setMessageListener(this::receive);
            mBitStreamFramer = new TetraBitStreamFramer(messageFramer, mode);
            mBitStreamFramer.setStartTimestamp(getStartTimestamp());
            TetraNetworkState networkState = new TetraNetworkState();

            for(int x = 0; x < TIMESLOT_COUNT; x++)
            {
                TetraDecoderState decoderState = new TetraDecoderState(x + 1, networkState);
                decoderState.setDuplicateEventDetector(getDuplicateEventDetector());
                Broadcaster<DecoderStateEvent> broadcaster = new Broadcaster<>();
                decoderState.setDecoderStateListener(broadcaster);
                broadcaster.addListener(getMessagePackager()::add);
                broadcaster.addListener(getChannelStateTracker());
                decoderState.addDecodeEventListener(getMessagePackager()::add);
                mDecoderStates[x] = decoderState;
            }
        }

        @Override
        public Decoder createDecoder()
        {
            DecodeConfigTetra config = new DecodeConfigTetra();
            config.setMode(mMode);
            return new TetraDecoder(config);
        }

        @Override
        protected void start()
        {
            for(TetraDecoderState decoderState : mDecoderStates)
            {
                decoderState.start();
            }
        }

        @Override
        protected void stop()
        {
            if(!isUsedDecoderMessages())
            {
                mBitStreamFramer.flush();
            }
        }

        @Override
        protected void processBitstream(ByteBuffer buffer)
        {
            mBitStreamFramer.receive(buffer);
            bitsProcessed(buffer.array().length * 8);
        }

        @Override
        protected void dispatch(IMessage message)
        {
            if(message instanceof SyncLossMessage)
            {
                for(TetraDecoderState decoderState : mDecoderStates)
                {
                    decoderState.receive(message);
                }
            }
            else if(message.getTimeslot() >= 1 && message.getTimeslot() <= TIMESLOT_COUNT)
            {
                mDecoderStates[message.getTimeslot() - 1].receive(message);
            }
        }
    }
}
