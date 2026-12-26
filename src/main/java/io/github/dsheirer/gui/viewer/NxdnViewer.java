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
import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.identifier.IdentifierUpdateNotification;
import io.github.dsheirer.identifier.configuration.FrequencyConfigurationIdentifier;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.Decoder;
import io.github.dsheirer.module.decode.nxdn.DecodeConfigNXDN;
import io.github.dsheirer.module.decode.nxdn.NXDNDecoder;
import io.github.dsheirer.module.decode.nxdn.NXDNDecoderState;
import io.github.dsheirer.module.decode.nxdn.NXDNMessageFramer;
import io.github.dsheirer.module.decode.nxdn.NXDNMessageProcessor;
import io.github.dsheirer.module.decode.nxdn.NXDNTrafficChannelManager;
import io.github.dsheirer.module.decode.nxdn.layer3.call.IPacketHeader;
import io.github.dsheirer.module.decode.nxdn.layer3.data.GPS;
import io.github.dsheirer.module.decode.nxdn.layer3.type.TransmissionMode;
import io.github.dsheirer.record.binary.BinaryReader;
import io.github.dsheirer.sample.Broadcaster;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.settings.Setting;
import io.github.dsheirer.settings.Settings;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;

/**
 * NXDN viewer panel for demodulated bitstream (.bits) and channel baseband (.wav, raw I/Q) recordings
 */
public class NxdnViewer extends RecordingViewer
{
    private ComboBox<ModeSelection> mModeComboBox;

    /**
     * Constructs an instance
     * @param settings (unused)
     */
    public NxdnViewer(Settings settings)
    {
        super("NXDN", Setting.VIEWER_NXDN_LAST_DIRECTORY);
        setLastFileSetting(Setting.VIEWER_NXDN_LAST_FILE);
        addSettings(new Label("Mode:"), getModeComboBox());
    }

    @Override
    protected RecordingProcessor createProcessor(File file)
    {
        return new Processor(file, getModeComboBox().getValue().getTransmissionMode(file));
    }

    /**
     * Transmission mode of the NXDN recording.
     */
    private ComboBox<ModeSelection> getModeComboBox()
    {
        if(mModeComboBox == null)
        {
            mModeComboBox = new ComboBox<>();
            mModeComboBox.getItems().addAll(ModeSelection.values());
            mModeComboBox.setValue(ModeSelection.AUTO);
            mModeComboBox.setTooltip(new Tooltip("Transmission mode of the recording.  Auto uses the file name: " +
                "4800 when it contains 4800, Type D when it contains TYPE_D or TYPE D, otherwise 9600."));
        }

        return mModeComboBox;
    }

    /**
     * Transmission mode selection, either a transmission mode or auto-detection from the recording file name.
     */
    private enum ModeSelection
    {
        M4800(TransmissionMode.M4800),
        M9600(TransmissionMode.M9600),
        TYPE_D(TransmissionMode.TYPE_D),
        AUTO(null);

        private final TransmissionMode mTransmissionMode;

        ModeSelection(TransmissionMode transmissionMode)
        {
            mTransmissionMode = transmissionMode;
        }

        /**
         * Transmission mode for the selection, using the file name for auto.
         * @param file recording
         * @return transmission mode
         */
        public TransmissionMode getTransmissionMode(File file)
        {
            if(mTransmissionMode != null)
            {
                return mTransmissionMode;
            }

            String name = file.getName().toUpperCase();

            if(name.contains("TYPE_D") || name.contains("TYPE D"))
            {
                return TransmissionMode.TYPE_D;
            }

            return name.contains("4800") ? TransmissionMode.M4800 : TransmissionMode.M9600;
        }

        @Override
        public String toString()
        {
            return mTransmissionMode != null ? mTransmissionMode.toString() : "Auto (File Name)";
        }
    }

    /**
     * NXDN recording processor
     */
    static class Processor extends RecordingProcessor
    {
        private final DecodeConfigNXDN mConfig = new DecodeConfigNXDN();
        private final NXDNMessageFramer mMessageFramer;
        private final NXDNDecoderState mDecoderState;

        /**
         * Constructs an instance
         * @param file to process
         * @param transmissionMode of the recording
         */
        Processor(File file, TransmissionMode transmissionMode)
        {
            super(file, ChannelStateTracker.singleChannel());
            mConfig.setTransmissionMode(transmissionMode);
            NXDNMessageProcessor messageProcessor = new NXDNMessageProcessor(mConfig);
            messageProcessor.setMessageListener(this::receive);
            mMessageFramer = new NXDNMessageFramer(messageProcessor, transmissionMode);
            mMessageFramer.setTimestamp(getStartTimestamp());

            Channel empty = new Channel("Empty");
            empty.setDecodeConfiguration(new DecodeConfigNXDN());

            //Temporary event bus to capture channel start processing requests
            EventBus eventBus = new EventBus("debug");
            eventBus.register(getMessagePackager());
            NXDNTrafficChannelManager trafficChannelManager = new NXDNTrafficChannelManager(empty);
            trafficChannelManager.setInterModuleEventBus(eventBus);
            trafficChannelManager.addDecodeEventListener(getMessagePackager()::add);

            mDecoderState = new NXDNDecoderState(empty, trafficChannelManager);
            Broadcaster<DecoderStateEvent> broadcaster = new Broadcaster<>();
            mDecoderState.setDuplicateEventDetector(getDuplicateEventDetector());
            mDecoderState.setDecoderStateListener(broadcaster);
            broadcaster.addListener(getMessagePackager()::add);
            broadcaster.addListener(getChannelStateTracker());
            mDecoderState.addDecodeEventListener(getMessagePackager()::add);

            if(getFrequency() > 0)
            {
                trafficChannelManager.setCurrentControlFrequency(getFrequency(), empty);
                FrequencyConfigurationIdentifier id = FrequencyConfigurationIdentifier.create(getFrequency());
                mDecoderState.getConfigurationIdentifierListener().receive(new IdentifierUpdateNotification(id,
                    IdentifierUpdateNotification.Operation.ADD, 0));
            }
        }

        @Override
        public Decoder createDecoder()
        {
            return new NXDNDecoder(mConfig);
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

    public static class A implements Listener<IMessage>
    {
        private Path mOutput;
        private int mTarget;

        public A(Path output, int target)
        {
            mOutput = output;
            mTarget = target;
        }

        @Override
        public void receive(IMessage message)
        {
            if(message instanceof GPS gps)
            {
                System.out.println(gps);

                IPacketHeader header = gps.getPacketSequence().getHeader();

                int id = header.getSource().getValue();

                if(mTarget != 0 && id != mTarget)
                {
                    return;
                }

                try
                {
                    Files.writeString(mOutput, gps + "\n", StandardOpenOption.APPEND);
                }
                catch(IOException e)
                {
                    e.printStackTrace();
                }
            }
        }
    }

    static void main() throws IOException
    {
        Path directory = Paths.get("/home/denny/SDRTrunk/recordings");
        int target = 0;
        Path output = directory.resolve(target == 0 ? "GPS.txt" : "GPS_" + target + ".txt");
        A a = new A(output, target);

        if(Files.exists(output))
        {
            Files.delete(output);
        }

        try
        {
            output.toFile().createNewFile();

            File[] files = directory.toFile().listFiles();

            if(files == null)
            {
                return;
            }

            List<File> fileList = Arrays.asList(files);
            Collections.sort(fileList);
            for(File file: fileList)
            {
                if(file.getName().endsWith(".bits"))
                {
                    if(file != null && file.exists())
                    {
                        DecodeConfigNXDN config = new DecodeConfigNXDN();
                        NXDNMessageProcessor messageProcessor = new NXDNMessageProcessor(config);

                        Channel empty = new Channel("Empty");
                        TransmissionMode transmissionMode = file.getName().contains("4800") ? TransmissionMode.M4800 : TransmissionMode.M9600;
                        config.setTransmissionMode(transmissionMode);
                        empty.setDecodeConfiguration(new DecodeConfigNXDN());
                        NXDNMessageFramer messageFramer = new NXDNMessageFramer(messageProcessor, transmissionMode);
                        messageProcessor.setMessageListener(a);

                        try(BinaryReader reader = new BinaryReader(file.toPath(), 200))
                        {
                            while(reader.hasNext())
                            {
                                ByteBuffer buffer = reader.next();
                                for(byte value : buffer.array())
                                {
                                    for(int x = 0; x <= 3; x++)
                                    {
                                        messageFramer.processWithHardSyncDetection(Dibit.parse(value, x));
                                    }
                                }
                            }
                        }
                        catch(Exception ioe)
                        {
                            ioe.printStackTrace();
                        }
                    }
                }
            }
        }
        catch(IOException ioe)
        {
            ioe.printStackTrace();
        }
    }
}
