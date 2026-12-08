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

import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.gui.nowplaying.ChannelStateStyle;
import javafx.geometry.Pos;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.cell.PropertyValueFactory;

/**
 * Message viewer table column that shows the channel state after each message, with the Now Playing view's labels
 * and colors.
 */
public final class ChannelStateColumn
{
    private ChannelStateColumn()
    {
    }

    /**
     * Creates the column for the message package's channel state
     */
    public static TableColumn<MessagePackage,State> create()
    {
        TableColumn<MessagePackage,State> column = new TableColumn<>();
        column.setPrefWidth(90);
        column.setText("State");
        column.setCellValueFactory(new PropertyValueFactory<>("channelState"));
        column.setCellFactory(tableColumn -> new TableCell<>()
        {
            @Override
            protected void updateItem(State state, boolean empty)
            {
                super.updateItem(state, empty);
                setText(empty || state == null ? null : state.getDisplayValue());
                setStyle(empty ? null : ChannelStateStyle.get(state));
                setAlignment(Pos.CENTER);
            }
        });
        return column;
    }
}
