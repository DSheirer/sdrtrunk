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
package io.github.dsheirer.gui.analog;

import io.github.dsheirer.gui.symbol.ChannelView;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.IMessageListener;
import io.github.dsheirer.module.Module;
import io.github.dsheirer.module.ProcessingChain;
import io.github.dsheirer.module.decode.analog.IAnalogSampleProvider;
import io.github.dsheirer.sample.Listener;
import javafx.scene.Node;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * Tabs for an analog channel: the decoder's existing view (the noise squelch view for NBFM, or the signal power view
 * for AM) and the modulation analysis view.  The decoder provides its channel samples to the modulation analysis only
 * while that tab is selected and the panel is showing.  JavaFX thread only.
 */
public class AnalogTabView extends ChannelView
{
    private final Node mDecoderView;
    private final AnalogModulationView mModulationView = new AnalogModulationView();
    private final TabPane mTabPane = new TabPane();
    private final Tab mModulationTab = new Tab("Modulation", mModulationView);
    private final MessageTapModule mMessageTapModule = new MessageTapModule(mModulationView.getMessageListener());
    private IAnalogSampleProvider mProvider;
    private ProcessingChain mProcessingChain;
    private boolean mRegistered;

    /**
     * Constructs an instance
     * @param decoderViewTitle title of the decoder's existing view tab
     * @param decoderView the decoder's existing view
     */
    public AnalogTabView(String decoderViewTitle, Node decoderView)
    {
        mDecoderView = decoderView;
        Tab decoderTab = new Tab(decoderViewTitle, decoderView);
        decoderTab.setClosable(false);
        mModulationTab.setClosable(false);
        mTabPane.getTabs().addAll(decoderTab, mModulationTab);
        mTabPane.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, newValue) -> update());
        VBox.setVgrow(mTabPane, Priority.ALWAYS);
        getChildren().add(mTabPane);
    }

    /**
     * Modulation analysis view
     */
    public AnalogModulationView getModulationView()
    {
        return mModulationView;
    }

    /**
     * Sets the analog decoder and its processing chain, or nulls to disconnect.
     * @param provider of the decoder's channel samples
     * @param processingChain of the decoder, for the channel's decoded messages
     * @param protocol shown in the modulation view legend
     */
    public void setSource(IAnalogSampleProvider provider, ProcessingChain processingChain, String protocol)
    {
        if(mProvider != null)
        {
            mProvider.removeAnalogSampleListener();
            mRegistered = false;
        }

        if(mProcessingChain != null)
        {
            mProcessingChain.removeModule(mMessageTapModule);
        }

        mProvider = provider;
        mProcessingChain = processingChain;
        mModulationView.clear();
        mModulationView.setProtocol(protocol);

        if(mProcessingChain != null)
        {
            mProcessingChain.addModule(mMessageTapModule);
        }

        update();
    }

    @Override
    public void setShowing(boolean showing)
    {
        super.setShowing(showing);

        if(mDecoderView instanceof ChannelView channelView)
        {
            channelView.setShowing(showing);
        }

        update();
    }

    /**
     * Registers the modulation analysis with the decoder while its tab is selected and showing.
     */
    private void update()
    {
        boolean register = mProvider != null && isShowing() && mModulationTab.isSelected();

        if(register && !mRegistered)
        {
            mModulationView.getAnalyzer().reset();
            mProvider.setAnalogSampleListener(mModulationView.getAnalyzer());
            mRegistered = true;
        }
        else if(!register && mRegistered)
        {
            mProvider.removeAnalogSampleListener();
            mRegistered = false;
        }
    }

    /**
     * Processing chain module that forwards the channel's decoded messages.
     */
    private static class MessageTapModule extends Module implements IMessageListener
    {
        private final Listener<IMessage> mListener;

        MessageTapModule(Listener<IMessage> listener)
        {
            mListener = listener;
        }

        @Override
        public Listener<IMessage> getMessageListener()
        {
            return mListener;
        }

        @Override
        public void reset() {}

        @Override
        public void start() {}

        @Override
        public void stop() {}
    }
}
