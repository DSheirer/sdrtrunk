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

package io.github.dsheirer.gui.settings.tuner;

import io.github.dsheirer.gui.settings.SettingsPage;
import io.github.dsheirer.gui.settings.SettingsPageType;
import io.github.dsheirer.gui.settings.SettingsSection;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.settings.source.ChannelizerType;
import io.github.dsheirer.settings.source.R8xUsableBandwidth;
import io.github.dsheirer.settings.source.TunerSettings;
import io.github.dsheirer.settings.source.TunerStrategy;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import org.controlsfx.control.ToggleSwitch;

/**
 * Tuner settings: channelizer type, tuner strategy, R8x usable bandwidth, RSPduo selection mode,
 * channel signal level measurement and tuner logging options
 */
public class TunerSettingsPage extends SettingsPage
{
    private static final String HELP_TEXT_POLYPHASE = "Polyphase (default) processes all channels from the tuner.  " +
        "This channelizer is more efficient when decoding 3 or more channels.";
    private static final String HELP_TEXT_HETERODYNE = "Heterodyne processes each channel on-demand.  This " +
        "channelizer may work better for computers with constrained resources when processing a small number of channels.";
    private static final String HELP_TEXT_FAST_CONVOLUTION = "Fast Convolution (Overlap-Save) processes all " +
        "channels from one FFT per block and applies each decoder's own filter, with much deeper adjacent channel " +
        "rejection.  It uses less CPU than polyphase with several channels, but with one channel at high tuner sample " +
        "rates it can use more.  Tuner sample rates that it can't use fall back to polyphase.";

    private TunerSettings mTunerSettings;
    private ChoiceBox<ChannelizerType> mChannelizerTypeChoiceBox;
    private ChoiceBox<RspDuoSelectionMode> mRspDuoTunerModeChoiceBox;
    private ToggleSwitch mChannelSignalLevelSwitch;
    private ChoiceBox<TunerStrategy> mTunerStrategyChoiceBox;
    private ChoiceBox<R8xUsableBandwidth> mR8xUsableBandwidthChoiceBox;
    private ToggleSwitch mDecodeQualityLoggingSwitch;
    private ToggleSwitch mTunerPlanningLoggingSwitch;

    public TunerSettingsPage(Settings settings)
    {
        super(SettingsPageType.TUNERS, settings);
        mTunerSettings = settings.getTunerSettings();

        SettingsSection channelizer = addSection("Channelizer");
        channelizer.addRow("Channelizer type", getChannelizerTypeChoiceBox()).requiresRestart()
            .defaultValue(getChannelizerTypeChoiceBox().valueProperty(), TunerSettings.DEFAULT_CHANNELIZER_TYPE,
                getChannelizerTypeChoiceBox()::setValue)
            .help(HELP_TEXT_POLYPHASE).help(HELP_TEXT_HETERODYNE)
            .help(HELP_TEXT_FAST_CONVOLUTION);

        SettingsSection strategy = addSection("Tuner Strategy");
        strategy.addRow("Strategy", getTunerStrategyChoiceBox())
            .defaultValue(getTunerStrategyChoiceBox().valueProperty(), TunerSettings.DEFAULT_TUNER_STRATEGY,
                getTunerStrategyChoiceBox()::setValue)
            .help("Coverage Optimization: loads and reuses each tuner as fully as possible, retuning a tuner when " +
                "that fits more channels.")
            .help("Decode Stability: avoids retuning tuners that carry a control or conventional channel.  A traffic " +
                "channel goes to a tuner that already covers it, then an idle tuner, then a tuner carrying only " +
                "traffic channels.  Idle tuners are moved ahead of time toward the traffic frequencies in use.  A " +
                "preferred tuner is always tried first.");

        SettingsSection r8x = addSection("RTL-SDR R820T / R828D");
        r8x.addRow("Usable bandwidth", getR8xUsableBandwidthChoiceBox()).requiresRestart()
            .defaultValue(getR8xUsableBandwidthChoiceBox().valueProperty(), TunerSettings.DEFAULT_R8X_USABLE_BANDWIDTH,
                getR8xUsableBandwidthChoiceBox()::setValue)
            .help("Share of the sample rate used for channels.  98% covers the widest span.  85% keeps channels " +
                "clear of the filter roll-off at the band edges, where decoding is less reliable, but a playlist that " +
                "needs the full span may need another tuner.");

        SettingsSection rspDuo = addSection("SDRplay RSPduo");
        rspDuo.addRow("RSPduo selection mode", getRspDuoTunerModeChoiceBox()).requiresRestart()
            .defaultValue(getRspDuoTunerModeChoiceBox().valueProperty(), TunerSettings.DEFAULT_RSP_DUO_TUNER_MODE,
                getRspDuoTunerModeChoiceBox()::setValue);

        SettingsSection channels = addSection("Channels");
        channels.addRow("Measure channel signal level", getChannelSignalLevelSwitch())
            .defaultValue(getChannelSignalLevelSwitch().selectedProperty(), TunerSettings.DEFAULT_CHANNEL_SIGNAL_LEVEL,
                getChannelSignalLevelSwitch()::setSelected)
            .help("Measures each channel's baseband power once a second, in dBFS, for the Signal column in Now " +
                "Playing. It's measured after the channelizer and channel filters, so it's a relative level that can " +
                "differ between channelizer types and channel bandwidths for the same signal. Adds a small amount of " +
                "processing to every channel. Takes effect immediately.");

        SettingsSection logging = addSection("Logging");
        logging.addRow("Log decode quality", getDecodeQualityLoggingSwitch())
            .defaultValue(getDecodeQualityLoggingSwitch().selectedProperty(), TunerSettings.DEFAULT_DECODE_QUALITY_LOGGING,
                getDecodeQualityLoggingSwitch()::setSelected)
            .help("Logs the decode quality of each control and conventional channel every 5 minutes, with the " +
                "channel's position in its tuner's band, to the application log.  Applies to channels started after " +
                "it's turned on.");
        logging.addRow("Log tuner planning", getTunerPlanningLoggingSwitch())
            .defaultValue(getTunerPlanningLoggingSwitch().selectedProperty(), TunerSettings.DEFAULT_TUNER_PLANNING_LOGGING,
                getTunerPlanningLoggingSwitch()::setSelected)
            .help("Logs learned traffic channel frequencies, tuner plan moves and tuners retuned to fit a traffic " +
                "channel, to the application log.");
    }

    /**
     * Switch to opt in to measuring the signal level of each channel.
     */
    private ToggleSwitch getChannelSignalLevelSwitch()
    {
        if(mChannelSignalLevelSwitch == null)
        {
            mChannelSignalLevelSwitch = new ToggleSwitch();
            mChannelSignalLevelSwitch.setSelected(mTunerSettings.isChannelSignalLevel());
            mChannelSignalLevelSwitch.selectedProperty().addListener((observable, oldValue, selected) ->
                mTunerSettings.setChannelSignalLevel(selected));
        }

        return mChannelSignalLevelSwitch;
    }

    private ToggleSwitch getDecodeQualityLoggingSwitch()
    {
        if(mDecodeQualityLoggingSwitch == null)
        {
            mDecodeQualityLoggingSwitch = new ToggleSwitch();
            mDecodeQualityLoggingSwitch.setSelected(mTunerSettings.isDecodeQualityLogging());
            mDecodeQualityLoggingSwitch.selectedProperty().addListener((observable, oldValue, selected) ->
                mTunerSettings.setDecodeQualityLogging(selected));
        }

        return mDecodeQualityLoggingSwitch;
    }

    private ToggleSwitch getTunerPlanningLoggingSwitch()
    {
        if(mTunerPlanningLoggingSwitch == null)
        {
            mTunerPlanningLoggingSwitch = new ToggleSwitch();
            mTunerPlanningLoggingSwitch.setSelected(mTunerSettings.isTunerPlanningLogging());
            mTunerPlanningLoggingSwitch.selectedProperty().addListener((observable, oldValue, selected) ->
                mTunerSettings.setTunerPlanningLogging(selected));
        }

        return mTunerPlanningLoggingSwitch;
    }

    private ChoiceBox<TunerStrategy> getTunerStrategyChoiceBox()
    {
        if(mTunerStrategyChoiceBox == null)
        {
            mTunerStrategyChoiceBox = new ChoiceBox<>();
            mTunerStrategyChoiceBox.getItems().addAll(TunerStrategy.values());
            mTunerStrategyChoiceBox.getSelectionModel().select(mTunerSettings.getTunerStrategy());
            mTunerStrategyChoiceBox.setOnAction(event ->
                mTunerSettings.setTunerStrategy(mTunerStrategyChoiceBox.getSelectionModel().getSelectedItem()));
        }

        return mTunerStrategyChoiceBox;
    }

    private ChoiceBox<R8xUsableBandwidth> getR8xUsableBandwidthChoiceBox()
    {
        if(mR8xUsableBandwidthChoiceBox == null)
        {
            mR8xUsableBandwidthChoiceBox = new ChoiceBox<>();
            mR8xUsableBandwidthChoiceBox.getItems().addAll(R8xUsableBandwidth.values());
            mR8xUsableBandwidthChoiceBox.getSelectionModel().select(mTunerSettings.getR8xUsableBandwidth());
            mR8xUsableBandwidthChoiceBox.setOnAction(event -> {
                mTunerSettings.setR8xUsableBandwidth(mR8xUsableBandwidthChoiceBox.getSelectionModel().getSelectedItem());

                Label label = new Label("Please restart the application for this change to take effect");
                label.setWrapText(true);
                Alert alert = new Alert(Alert.AlertType.WARNING);
                alert.setHeaderText("Restart Required");
                alert.getDialogPane().setContent(label);
                alert.initOwner(((Node)getR8xUsableBandwidthChoiceBox()).getScene().getWindow());
                alert.show();
            });
        }

        return mR8xUsableBandwidthChoiceBox;
    }

    private ChoiceBox<ChannelizerType> getChannelizerTypeChoiceBox()
    {
        if(mChannelizerTypeChoiceBox == null)
        {
            mChannelizerTypeChoiceBox = new ChoiceBox<>();
            mChannelizerTypeChoiceBox.getItems().addAll(ChannelizerType.values());

            ChannelizerType current = mTunerSettings.getChannelizerType();
            mChannelizerTypeChoiceBox.getSelectionModel().select(current);

            mChannelizerTypeChoiceBox.setOnAction(event -> {
                ChannelizerType selected = mChannelizerTypeChoiceBox.getSelectionModel().getSelectedItem();
                mTunerSettings.setChannelizerType(selected);

                Label label = new Label("Please restart the application for this change to take effect");
                label.setWrapText(true);
                Alert alert = new Alert(Alert.AlertType.WARNING);
                alert.setHeaderText("Restart Required");
                alert.getDialogPane().setContent(label);
                alert.initOwner(((Node)getChannelizerTypeChoiceBox()).getScene().getWindow());
                alert.show();
            });
        }

        return mChannelizerTypeChoiceBox;
    }

    private ChoiceBox<RspDuoSelectionMode> getRspDuoTunerModeChoiceBox()
    {
        if(mRspDuoTunerModeChoiceBox == null)
        {
            mRspDuoTunerModeChoiceBox = new ChoiceBox<>();
            mRspDuoTunerModeChoiceBox.getItems().addAll(RspDuoSelectionMode.values());

            RspDuoSelectionMode current = mTunerSettings.getRspDuoTunerMode();
            mRspDuoTunerModeChoiceBox.getSelectionModel().select(current);

            mRspDuoTunerModeChoiceBox.setOnAction(event -> {
                RspDuoSelectionMode selected = mRspDuoTunerModeChoiceBox.getSelectionModel().getSelectedItem();
                mTunerSettings.setRspDuoTunerMode(selected);

                Label label = new Label("Please restart the application for this change to take effect");
                label.setWrapText(true);
                Alert alert = new Alert(Alert.AlertType.WARNING);
                alert.setHeaderText("Restart Required");
                alert.getDialogPane().setContent(label);
                alert.initOwner(((Node)getRspDuoTunerModeChoiceBox()).getScene().getWindow());
                alert.show();
            });
        }

        return mRspDuoTunerModeChoiceBox;
    }
}
