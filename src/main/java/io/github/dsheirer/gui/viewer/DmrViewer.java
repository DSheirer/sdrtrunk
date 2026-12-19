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

import com.google.common.eventbus.EventBus;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.Decoder;
import io.github.dsheirer.module.decode.dmr.DMRCrcMaskManager;
import io.github.dsheirer.module.decode.dmr.DMRDecoder;
import io.github.dsheirer.module.decode.dmr.DMRDecoderState;
import io.github.dsheirer.module.decode.dmr.DMRHardSymbolProcessor;
import io.github.dsheirer.module.decode.dmr.DMRMessageFramer;
import io.github.dsheirer.module.decode.dmr.DMRMessageProcessor;
import io.github.dsheirer.module.decode.dmr.DMRTrafficChannelManager;
import io.github.dsheirer.module.decode.dmr.DecodeConfigDMR;
import io.github.dsheirer.sample.Broadcaster;
import io.github.dsheirer.settings.Setting;
import java.io.File;
import java.nio.ByteBuffer;
import javafx.scene.control.CheckBox;

/**
 * DMR viewer panel for demodulated bitstream (.bits) and channel baseband (.wav, raw I/Q) recordings
 */
public class DmrViewer extends RecordingViewer
{
    private CheckBox mUseCompressedTalkgroups;

    /**
     * Constructs an instance
     */
    public DmrViewer()
    {
        super("DMR", Setting.VIEWER_DMR_LAST_DIRECTORY, 0, 1, 2);
        addSettings(getUseCompressedTalkgroups());
    }

    @Override
    protected RecordingProcessor createProcessor(File file)
    {
        return new Processor(file, getUseCompressedTalkgroups().isSelected());
    }

    /**
     * Use Hytera Tier 3 Compressed Talkgroups
     */
    private CheckBox getUseCompressedTalkgroups()
    {
        if(mUseCompressedTalkgroups == null)
        {
            mUseCompressedTalkgroups = new CheckBox("Use Hytera Tier III Compressed Talkgroups");
        }

        return mUseCompressedTalkgroups;
    }

    /**
     * DMR recording processor
     */
    static class Processor extends RecordingProcessor
    {
        private final DecodeConfigDMR mConfig = new DecodeConfigDMR();
        private final DMRMessageFramer mMessageFramer;
        private final DMRHardSymbolProcessor mSymbolProcessor;
        private final DMRDecoderState mDecoderState1;
        private final DMRDecoderState mDecoderState2;

        /**
         * Constructs an instance
         * @param file to process
         * @param useCompressedTalkgroups for Hytera Tier III
         */
        Processor(File file, boolean useCompressedTalkgroups)
        {
            super(file, ChannelStateTracker.multiChannel(1, 2));
            mConfig.setUseCompressedTalkgroups(useCompressedTalkgroups);
            DMRCrcMaskManager crcMaskManager = new DMRCrcMaskManager(false);
            mMessageFramer = new DMRMessageFramer(crcMaskManager);
            mMessageFramer.setTimestamp(getStartTimestamp());
            mSymbolProcessor = new DMRHardSymbolProcessor(mMessageFramer);
            DMRMessageProcessor messageProcessor = new DMRMessageProcessor(mConfig, crcMaskManager);
            mMessageFramer.setListener(messageProcessor);
            messageProcessor.setMessageListener(this::receive);

            //Temporary event bus to capture channel start processing requests
            EventBus eventBus = new EventBus("debug");
            eventBus.register(getMessagePackager());
            Channel empty = new Channel("Empty");
            empty.setDecodeConfiguration(new DecodeConfigDMR());
            DMRTrafficChannelManager trafficChannelManager = new DMRTrafficChannelManager(empty);
            trafficChannelManager.setInterModuleEventBus(eventBus);
            trafficChannelManager.addDecodeEventListener(getMessagePackager()::add);

            mDecoderState1 = createDecoderState(empty, 1, trafficChannelManager);
            mDecoderState2 = createDecoderState(empty, 2, trafficChannelManager);
        }

        /**
         * Creates a decoder state for the timeslot.
         */
        private DMRDecoderState createDecoderState(Channel channel, int timeslot,
                                                   DMRTrafficChannelManager trafficChannelManager)
        {
            DMRDecoderState decoderState = new DMRDecoderState(channel, timeslot, trafficChannelManager);
            decoderState.setDuplicateEventDetector(getDuplicateEventDetector());
            Broadcaster<DecoderStateEvent> broadcaster = new Broadcaster<>();
            decoderState.setDecoderStateListener(broadcaster);
            broadcaster.addListener(getMessagePackager()::add);
            broadcaster.addListener(getChannelStateTracker());
            decoderState.addDecodeEventListener(getMessagePackager()::add);
            return decoderState;
        }

        @Override
        public Decoder createDecoder()
        {
            return new DMRDecoder(mConfig, false);
        }

        @Override
        protected void start()
        {
            mMessageFramer.start();
            mDecoderState1.start();
            mDecoderState2.start();
        }

        @Override
        protected void processBitstream(ByteBuffer buffer)
        {
            mSymbolProcessor.receive(buffer);
            bitsProcessed(buffer.array().length * 8);
        }

        @Override
        protected void dispatch(IMessage message)
        {
            if(message.getTimeslot() == 1)
            {
                mDecoderState1.receive(message);
            }
            else if(message.getTimeslot() == 2)
            {
                mDecoderState2.receive(message);
            }
        }
    }
}
