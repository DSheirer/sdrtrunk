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

package io.github.dsheirer.gui.symbol;

import io.github.dsheirer.gui.spectrum.SpectralDisplayTheme;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.properties.SystemProperties;
import javafx.beans.value.ObservableValue;
import javafx.geometry.Side;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * Tabbed display of a decoder's demodulated symbols: the symbol view (symbol phase over time) and the modulation
 * analysis view.  Only the selected view displays symbols (the symbol view stays registered and discards symbols while hidden),
 * and the decoder only provides the symbol traces while the modulation view is selected and showing.
 *
 * Use this class on the JavaFX application thread.
 */
public class SymbolTabView extends ChannelView
{
    private static final String PROPERTY_SELECTED_TAB = "symbol.view.selected.tab";
    private static final String TAB_SYMBOLS = "symbols";
    private static final String TAB_MODULATION = "modulation";
    private final SymbolView mSymbolView = new SymbolView();
    private final ModulationView mModulationView = new ModulationView();
    private final Tab mSymbolsTab = new Tab("Symbols", mSymbolView);
    private final Tab mModulationTab = new Tab("Modulation", mModulationView);
    private final TabPane mTabPane = new TabPane(mSymbolsTab, mModulationTab);
    private FeedbackDecoder mFeedbackDecoder;

    /**
     * Constructs an instance.  Construct on the JavaFX application thread.
     */
    public SymbolTabView()
    {
        mTabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        mTabPane.setSide(Side.TOP);

        if(TAB_MODULATION.equals(SystemProperties.getInstance().get(PROPERTY_SELECTED_TAB, TAB_SYMBOLS)))
        {
            mTabPane.getSelectionModel().select(mModulationTab);
        }

        mTabPane.getSelectionModel().selectedItemProperty().addListener((ob, ov, nv) -> {
            SystemProperties.getInstance().set(PROPERTY_SELECTED_TAB, nv == mModulationTab ? TAB_MODULATION :
                    TAB_SYMBOLS);
            update();
        });

        VBox.setVgrow(mTabPane, Priority.ALWAYS);
        getChildren().add(mTabPane);
    }

    /**
     * Applies the theme colors now and whenever the theme changes.  JavaFX thread only.
     * @param theme to follow, for example the theme shared by the spectral displays
     */
    public void followTheme(ObservableValue<SpectralDisplayTheme> theme)
    {
        mSymbolView.followTheme(theme);
        theme.addListener((ob, ov, nv) -> mModulationView.setTheme(nv));
        mModulationView.setTheme(theme.getValue());
    }

    /**
     * Updates the views with the currently displayed protocol
     * @param protocol that is being processed/displayed.
     */
    public void setProtocol(String protocol)
    {
        mSymbolView.setProtocol(protocol);
        mModulationView.setProtocol(protocol);
    }

    /**
     * Registers the decoder with the views.
     * @param feedbackDecoder for this view
     */
    public void setSymbolProvider(FeedbackDecoder feedbackDecoder)
    {
        removeSymbolProvider();
        mFeedbackDecoder = feedbackDecoder;
        mSymbolView.setSymbolProvider(feedbackDecoder);
        mModulationView.clear();
        update();
    }

    /**
     * Removes the current decoder from the views.
     */
    public void removeSymbolProvider()
    {
        if(mFeedbackDecoder != null)
        {
            mFeedbackDecoder.removeSymbolSampleListener();
        }

        mSymbolView.removeSymbolProvider();
        mFeedbackDecoder = null;
    }

    @Override
    public void setShowing(boolean showing)
    {
        super.setShowing(showing);
        update();
    }

    /**
     * Indicates if the modulation tab is selected.
     */
    public boolean isModulationSelected()
    {
        return mTabPane.getSelectionModel().getSelectedItem() == mModulationTab;
    }

    /**
     * Shows the selected view and registers the modulation view for symbols with their traces only while
     * it is selected and showing.
     */
    private void update()
    {
        boolean modulation = isModulationSelected();
        mSymbolView.setShowing(isShowing() && !modulation);
        mModulationView.setShowing(isShowing() && modulation);

        if(mFeedbackDecoder != null)
        {
            if(isShowing() && modulation)
            {
                mFeedbackDecoder.setSymbolSampleListener(mModulationView);
            }
            else
            {
                mFeedbackDecoder.removeSymbolSampleListener();
            }
        }
    }
}
