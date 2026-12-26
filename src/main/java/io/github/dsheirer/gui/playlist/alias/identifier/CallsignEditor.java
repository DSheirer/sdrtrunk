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

import io.github.dsheirer.alias.id.callsign.Callsign;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;

/**
 * Editor for callsign alias identifiers
 */
public class CallsignEditor extends IdentifierEditor<Callsign>
{
    private TextField mCallsignField;
    private boolean mLoading = false;

    /**
     * Constructs an instance
     */
    public CallsignEditor()
    {
        GridPane gridPane = new GridPane();
        gridPane.setHgap(5);

        Label label = new Label("Callsign");
        label.setLabelFor(getCallsignField());
        GridPane.setConstraints(label, 0, 0);
        gridPane.getChildren().add(label);

        GridPane.setConstraints(getCallsignField(), 1, 0);
        gridPane.getChildren().add(getCallsignField());

        getChildren().add(gridPane);
    }

    @Override
    public void setItem(Callsign item)
    {
        super.setItem(item);
        mLoading = true;
        getCallsignField().setText(item != null && item.getCallsign() != null ? item.getCallsign() : "");
        mLoading = false;
        modifiedProperty().set(false);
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

    private TextField getCallsignField()
    {
        if(mCallsignField == null)
        {
            mCallsignField = new TextField();
            mCallsignField.setTooltip(new Tooltip("Callsign (ie W1AW or KD0WY/R).  Matches without regard to case."));
            mCallsignField.textProperty().addListener((observable, oldValue, newValue) -> {
                if(!mLoading && getItem() != null)
                {
                    getItem().setCallsign(newValue);
                    modifiedProperty().set(true);
                }
            });
        }

        return mCallsignField;
    }
}
