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

package io.github.dsheirer.gui.playlist.alias.identifier;

import io.github.dsheirer.alias.id.radio.RadioFormat;
import io.github.dsheirer.alias.id.radio.RadioRange;
import io.github.dsheirer.gui.control.HexFormatter;
import io.github.dsheirer.gui.control.IntegerFormatter;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.settings.identifier.IntegerFormat;
import io.github.dsheirer.protocol.Protocol;
import java.util.ArrayList;
import java.util.List;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.geometry.HPos;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Editor for radio ID range alias identifiers
 */
public class RadioIdRangeEditor extends IdentifierEditor<RadioRange>
{
    private static final Logger mLog = LoggerFactory.getLogger(RadioIdRangeEditor.class);

    private Settings mSettings;
    private Label mProtocolLabel;
    private Label mFormatLabel;
    private TextField mMinRadioIdField;
    private TextField mMaxRadioIdField;
    private TextFormatter<Integer> mMinIntegerTextFormatter;
    private TextFormatter<Integer> mMaxIntegerTextFormatter;
    private List<RadioIdDetail> mRadioDetails;
    private MinRadioValueChangeListener mMinRadioValueChangeListener = new MinRadioValueChangeListener();
    private MaxRadioValueChangeListener mMaxRadioValueChangeListener = new MaxRadioValueChangeListener();

    /**
     * Constructs an instance
     * @param settings for determining user preferred radio ID formats
     */
    private Label mValueLabel;
    private Label mDashLabel;

    public RadioIdRangeEditor(Settings settings)
    {
        mSettings = settings;
        mRadioDetails = createRadioDetails();

        GridPane gridPane = new GridPane();
        gridPane.setHgap(5);
        gridPane.setVgap(3);

        GridPane.setConstraints(getProtocolLabel(), 0, 0);
        gridPane.getChildren().add(getProtocolLabel());

        mValueLabel = new Label("Radio ID Range");
        mValueLabel.setLabelFor(getMinRadioIdField());
        mValueLabel.setAccessibleText("Radio ID Range start");
        GridPane.setHalignment(mValueLabel, HPos.RIGHT);
        GridPane.setConstraints(mValueLabel, 1, 0);
        gridPane.getChildren().add(mValueLabel);

        GridPane.setConstraints(getMinRadioIdField(), 2, 0);
        gridPane.getChildren().add(getMinRadioIdField());

        mDashLabel = new Label("-");
        mDashLabel.setLabelFor(getMaxRadioIdField());
        mDashLabel.setAccessibleText("Radio ID Range end");
        Label dashLabel = mDashLabel;
        GridPane.setConstraints(dashLabel, 3, 0);
        gridPane.getChildren().add(dashLabel);

        GridPane.setConstraints(getMaxRadioIdField(), 4, 0);
        gridPane.getChildren().add(getMaxRadioIdField());

        GridPane.setConstraints(getFormatLabel(), 5, 0);
        gridPane.getChildren().add(getFormatLabel());

        getChildren().add(gridPane);
    }

    @Override
    public void setItem(RadioRange item)
    {
        super.setItem(item);

        RadioRange radioRange = getItem();

        getProtocolLabel().setDisable(radioRange == null);
        getMinRadioIdField().setDisable(radioRange == null);
        getMaxRadioIdField().setDisable(radioRange == null);

        if(radioRange != null)
        {
            getProtocolLabel().setText(radioRange.getProtocol().toString());
            String label = RadioFormat.getIdentifierLabel(radioRange.getProtocol()) + " Range";
            mValueLabel.setText(label);
            mValueLabel.setAccessibleText(label + " start");
            mDashLabel.setAccessibleText(label + " end");
            updateTextFormatter();
        }
        else
        {
            getProtocolLabel().setText("Unrecognized Protocol");
            getMinRadioIdField().setText(null);
            getMaxRadioIdField().setText(null);
        }

        modifiedProperty().set(false);
    }

    private void updateTextFormatter()
    {
        if(mMinIntegerTextFormatter != null)
        {
            mMinIntegerTextFormatter.valueProperty().removeListener(mMinRadioValueChangeListener);
        }

        if(mMaxIntegerTextFormatter != null)
        {
            mMaxIntegerTextFormatter.valueProperty().removeListener(mMaxRadioValueChangeListener);
        }

        IntegerFormat format = mSettings.getTalkgroupFormatSettings().getTalkgroupFormat(getItem().getProtocol());

        if(format != null)
        {
            RadioIdDetail radioIdDetail = getRadioDetail(getItem().getProtocol(), format);

            if(radioIdDetail != null)
            {
                mMinIntegerTextFormatter = radioIdDetail.getMinTextFormatter();
                Integer minValue = getItem() != null ? getItem().getMinRadio() : null;
                mMinRadioIdField.setTextFormatter(mMinIntegerTextFormatter);
                mMinRadioIdField.setTooltip(new Tooltip(radioIdDetail.getTooltip()));
                mMinIntegerTextFormatter.setValue(minValue);
                mMinIntegerTextFormatter.valueProperty().addListener(mMinRadioValueChangeListener);

                mMaxIntegerTextFormatter = radioIdDetail.getMaxTextFormatter();
                Integer maxValue = getItem() != null ? getItem().getMaxRadio() : null;
                mMaxRadioIdField.setTextFormatter(mMaxIntegerTextFormatter);
                mMaxRadioIdField.setTooltip(new Tooltip(radioIdDetail.getTooltip()));
                mMaxIntegerTextFormatter.setValue(maxValue);
                mMaxIntegerTextFormatter.valueProperty().addListener(mMaxRadioValueChangeListener);

                getFormatLabel().setText(radioIdDetail.getTooltip());
            }
            else
            {
                mLog.warn("Couldn't find radio ID detail for protocol [" + getItem().getProtocol() +
                        "] and format [" + format + "]");
                getFormatLabel().setText(" ");
            }
        }
        else
        {
            getFormatLabel().setText(" ");
            mMinIntegerTextFormatter.setValue(null);
            mMaxIntegerTextFormatter.setValue(null);
        }
    }

    @Override
    public void save()
    {
        //no-op
    }

    @Override
    public void dispose()
    {
        //no-op
    }

    private Label getFormatLabel()
    {
        if(mFormatLabel == null)
        {
            mFormatLabel = new Label(" ");
        }

        return mFormatLabel;
    }

    private Label getProtocolLabel()
    {
        if(mProtocolLabel == null)
        {
            mProtocolLabel = new Label();
        }

        return mProtocolLabel;
    }

    private TextField getMinRadioIdField()
    {
        if(mMinRadioIdField == null)
        {
            mMinRadioIdField = new TextField();
            mMinRadioIdField.setTextFormatter(mMinIntegerTextFormatter);
        }

        return mMinRadioIdField;
    }

    private TextField getMaxRadioIdField()
    {
        if(mMaxRadioIdField == null)
        {
            mMaxRadioIdField = new TextField();
            mMaxRadioIdField.setTextFormatter(mMinIntegerTextFormatter);
        }

        return mMaxRadioIdField;
    }

    public class MinRadioValueChangeListener implements ChangeListener<Integer>
    {
        @Override
        public void changed(ObservableValue<? extends Integer> observable, Integer oldValue, Integer newValue)
        {
            if(getItem() != null)
            {
                getItem().setMinRadio(newValue != null ? newValue : 0);
                modifiedProperty().set(true);
            }
        }
    }

    public class MaxRadioValueChangeListener implements ChangeListener<Integer>
    {
        @Override
        public void changed(ObservableValue<? extends Integer> observable, Integer oldValue, Integer newValue)
        {
            if(getItem() != null)
            {
                getItem().setMaxRadio(newValue != null ? newValue : 0);
                modifiedProperty().set(true);
            }
        }
    }

    /**
     * Radio ID detail formatting details for the specified protocol and format
     * @param protocol for the talkgroup
     * @param integerFormat for formatting the value
     * @return detail or null
     */
    private RadioIdDetail getRadioDetail(Protocol protocol, IntegerFormat integerFormat)
    {
        for(RadioIdDetail detail: mRadioDetails)
        {
            if(detail.getProtocol() == protocol && detail.getIntegerFormat() == integerFormat)
            {
                return detail;
            }
        }

        mLog.warn("Unable to find radio id range editor for protocol [" + protocol + "] and format [" + integerFormat +
                "] - using default editor");

        //Use a default instance
        for(RadioIdDetail detail: mRadioDetails)
        {
            if(detail.getProtocol() == Protocol.UNKNOWN && detail.getIntegerFormat() == integerFormat)
            {
                return detail;
            }
        }

        mLog.warn("No Radio ID Detail is configured for protocol [" + protocol + "] and format [" + integerFormat + "]");
        return null;
    }

    /**
     * Creates a set of radio ID details with integer text formatters
     */
    private List<RadioIdDetail> createRadioDetails()
    {
        List<RadioIdDetail> details = new ArrayList<>();
        details.add(new RadioIdDetail(Protocol.APCO25, IntegerFormat.DECIMAL, new IntegerFormatter(0,0xFFFFFF),
                new IntegerFormatter(0,0xFFFFFF), "Format: 0 - 16777215"));
        details.add(new RadioIdDetail(Protocol.APCO25, IntegerFormat.HEXADECIMAL, new HexFormatter(0,0xFFFFFF),
                new HexFormatter(0,0xFFFFFF), "Format: 0 - FFFFFF"));
        details.add(new RadioIdDetail(Protocol.MDC1200, IntegerFormat.DECIMAL, new IntegerFormatter(1,0xFFFF),
                new IntegerFormatter(1,0xFFFF), "Format: 1 - 65535"));
        details.add(new RadioIdDetail(Protocol.MDC1200, IntegerFormat.HEXADECIMAL, new HexFormatter(1,0xFFFF),
                new HexFormatter(1,0xFFFF), "Format: 1 - FFFF"));
        details.add(new RadioIdDetail(Protocol.FLEX, IntegerFormat.DECIMAL, new IntegerFormatter(1,Integer.MAX_VALUE),
                new IntegerFormatter(1,Integer.MAX_VALUE), "Format: 1 - 2147483647"));
        details.add(new RadioIdDetail(Protocol.FLEX, IntegerFormat.HEXADECIMAL, new HexFormatter(1,Integer.MAX_VALUE),
                new HexFormatter(1,Integer.MAX_VALUE), "Format: 1 - 7FFFFFFF"));
        details.add(new RadioIdDetail(Protocol.POCSAG, IntegerFormat.DECIMAL, new IntegerFormatter(0,0x1FFFFF),
                new IntegerFormatter(0,0x1FFFFF), "Format: 0 - 2097151"));
        details.add(new RadioIdDetail(Protocol.POCSAG, IntegerFormat.HEXADECIMAL, new HexFormatter(0,0x1FFFFF),
                new HexFormatter(0,0x1FFFFF), "Format: 0 - 1FFFFF"));
        details.add(new RadioIdDetail(Protocol.EDACS, IntegerFormat.DECIMAL, new IntegerFormatter(1,0xFFFFF),
                new IntegerFormatter(1,0xFFFFF), "Format: 1 - 1048575"));
        details.add(new RadioIdDetail(Protocol.EDACS, IntegerFormat.FORMATTED, new IntegerFormatter(1,0xFFFFF),
                new IntegerFormatter(1,0xFFFFF), "Format: 1 - 1048575"));
        details.add(new RadioIdDetail(Protocol.EDACS, IntegerFormat.HEXADECIMAL, new HexFormatter(1,0xFFFFF),
                new HexFormatter(1,0xFFFFF), "Format: 1 - FFFFF"));
        details.add(new RadioIdDetail(Protocol.MOTOROLA_TYPE_II, IntegerFormat.DECIMAL, new IntegerFormatter(0,0xFFFF),
                new IntegerFormatter(0,0xFFFF), "Format: 0 - 65535"));
        details.add(new RadioIdDetail(Protocol.MOTOROLA_TYPE_II, IntegerFormat.HEXADECIMAL, new HexFormatter(0,0xFFFF),
                new HexFormatter(0,0xFFFF), "Format: 0 - FFFF"));
        details.add(new RadioIdDetail(Protocol.NXDN, IntegerFormat.DECIMAL, new IntegerFormatter(1,0xFFFF),
                new IntegerFormatter(1,0xFFFF),"Format: 1 - 65,535"));
        details.add(new RadioIdDetail(Protocol.NXDN, IntegerFormat.HEXADECIMAL, new HexFormatter(1,0xFFFF),
                new HexFormatter(1,0xFFFF),"Format: 1 - FFFF"));
        details.add(new RadioIdDetail(Protocol.OPENSKY, IntegerFormat.DECIMAL, new IntegerFormatter(1,9999999),
                new IntegerFormatter(1,9999999), "Format: 1 - 9999999 (last 7 digits of unit ID)"));
        details.add(new RadioIdDetail(Protocol.PASSPORT, IntegerFormat.DECIMAL, new IntegerFormatter(0,0x7FFFFF),
                new IntegerFormatter(0,0x7FFFFF), "Format: 0 - 8388607"));
        details.add(new RadioIdDetail(Protocol.PASSPORT, IntegerFormat.HEXADECIMAL, new HexFormatter(0,0x7FFFFF),
                new HexFormatter(0,0x7FFFFF), "Format: 0 - 7FFFFF"));
        details.add(new RadioIdDetail(Protocol.UNKNOWN, IntegerFormat.DECIMAL, new IntegerFormatter(0,16777215),
                new IntegerFormatter(0,16777215), "Format: 0 - FFFFFF"));
        details.add(new RadioIdDetail(Protocol.UNKNOWN, IntegerFormat.FORMATTED, new IntegerFormatter(0,16777215),
                new IntegerFormatter(0,16777215), "Format: 0 - FFFFFF"));
        details.add(new RadioIdDetail(Protocol.UNKNOWN, IntegerFormat.HEXADECIMAL, new HexFormatter(0,16777215),
                new HexFormatter(0,16777215), "Format: 0 - FFFFFF"));
        details.add(new RadioIdDetail(Protocol.TETRA, IntegerFormat.DECIMAL, new IntegerFormatter(1,16777215),
                new IntegerFormatter(1,16777215), "Format: 1 - 16777215"));
        details.add(new RadioIdDetail(Protocol.TETRA, IntegerFormat.HEXADECIMAL, new HexFormatter(1,0xFFFFFF),
                new HexFormatter(1,0xFFFFFF), "Format: 1 - FFFFFF"));
        details.add(new RadioIdDetail(Protocol.TETRAPOL, IntegerFormat.DECIMAL, new IntegerFormatter(0,999999999),
                new IntegerFormatter(0,999999999), "Format: 0 - 999999999 (RRRFSSIII)"));
        details.add(new RadioIdDetail(Protocol.TETRAPOL, IntegerFormat.HEXADECIMAL, new HexFormatter(0,0x3B9AC9FF),
                new HexFormatter(0,0x3B9AC9FF), "Format: 0 - 3B9AC9FF"));
        details.add(new RadioIdDetail(Protocol.DMR, IntegerFormat.DECIMAL, new IntegerFormatter(0,16777215),
                new IntegerFormatter(0,16777215), "Format: 0 - 16777215"));
        details.add(new RadioIdDetail(Protocol.DMR, IntegerFormat.HEXADECIMAL, new HexFormatter(0,16777215),
                new HexFormatter(0,16777215), "Format: 0 - FFFFFF"));
        details.add(new RadioIdDetail(Protocol.DPMR, IntegerFormat.DECIMAL, new IntegerFormatter(0,0xFFFFFF),
                new IntegerFormatter(0,0xFFFFFF), "Format: 0 - 16777215"));
        details.add(new RadioIdDetail(Protocol.DPMR, IntegerFormat.HEXADECIMAL, new HexFormatter(0,0xFFFFFF),
                new HexFormatter(0,0xFFFFFF), "Format: 0 - FFFFFF"));
        return details;
    }

    public class RadioIdDetail
    {
        private Protocol mProtocol;
        private IntegerFormat mIntegerFormat;
        private TextFormatter<Integer> mMinTextFormatter;
        private TextFormatter<Integer> mMaxTextFormatter;
        private String mTooltip;

        public RadioIdDetail(Protocol protocol, IntegerFormat integerFormat, TextFormatter<Integer> minTextFormatter,
                             TextFormatter<Integer> maxTextFormatter, String tooltip)
        {
            mProtocol = protocol;
            mIntegerFormat = integerFormat;
            mMinTextFormatter = minTextFormatter;
            mMaxTextFormatter = maxTextFormatter;
            mTooltip = tooltip;
        }

        public Protocol getProtocol()
        {
            return mProtocol;
        }

        public IntegerFormat getIntegerFormat()
        {
            return mIntegerFormat;
        }

        public TextFormatter<Integer> getMinTextFormatter()
        {
            return mMinTextFormatter;
        }

        public TextFormatter<Integer> getMaxTextFormatter()
        {
            return mMaxTextFormatter;
        }

        public String getTooltip()
        {
            return mTooltip;
        }
    }
}
