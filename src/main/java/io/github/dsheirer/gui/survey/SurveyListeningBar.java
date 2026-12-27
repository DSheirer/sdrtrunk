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

package io.github.dsheirer.gui.survey;

import io.github.dsheirer.module.survey.SurveyEntry;
import java.text.DecimalFormat;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import jiconfont.icons.font_awesome.FontAwesome;
import jiconfont.javafx.IconFontFX;
import jiconfont.javafx.IconNode;

/**
 * Bar over the survey spectral display while the user listens to a signal: names the signal and has a stop button, so
 * listening can be stopped whichever signal is selected.  Hidden while not listening.
 */
class SurveyListeningBar extends HBox
{
    private static final DecimalFormat MHZ = new DecimalFormat("0.000000");

    static
    {
        IconFontFX.register(FontAwesome.getIconFont());
    }

    private final Label mLabel = new Label();
    private final Button mStopButton = new Button("Stop");

    /**
     * Constructs an instance, hidden
     * @param stopAction that stops listening
     */
    SurveyListeningBar(Runnable stopAction)
    {
        super(8);
        setAlignment(Pos.CENTER_LEFT);
        setMinSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        //Dark with either theme, like the display's configuration panel.  The looked up colors style the button.
        setStyle("-fx-base: #3a3d41; -fx-background-color: rgba(28, 30, 33, 0.88); -fx-background-radius: 6; " +
            "-fx-border-color: #39FF14; -fx-border-radius: 6; -fx-padding: 4 6 4 8;");

        IconNode speaker = new IconNode(FontAwesome.VOLUME_UP);
        speaker.setIconSize(14);
        speaker.setFill(SurveyLayer.LISTENING_COLOR);
        mLabel.setStyle("-fx-text-fill: #ffffff;");
        IconNode stop = new IconNode(FontAwesome.STOP);
        stop.setIconSize(11);
        stop.setFill(Color.web("#FF6B62"));
        mStopButton.setGraphic(stop);
        mStopButton.setStyle("-fx-text-fill: #ffffff; -fx-padding: 2 8 2 8;");
        mStopButton.setFocusTraversable(false);
        mStopButton.setTooltip(new Tooltip("Stop listening (Escape while the spectrum has the focus)"));
        mStopButton.setOnAction(event -> stopAction.run());

        getChildren().addAll(speaker, mLabel, mStopButton);
        show(null);
    }

    /**
     * Shows the signal listened to.  JavaFX thread.
     * @param entry listened to, or null to hide the bar
     */
    void show(SurveyEntry entry)
    {
        if(entry != null)
        {
            mLabel.setText("Listening: " + MHZ.format(entry.getFrequency() / 1E6) + " MHz");
        }

        setVisible(entry != null);
        setManaged(entry != null);
    }

    /**
     * Stop button
     */
    Button getStopButton()
    {
        return mStopButton;
    }

    /**
     * Text that names the signal
     */
    String getText()
    {
        return mLabel.getText();
    }
}
