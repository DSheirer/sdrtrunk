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

import io.github.dsheirer.alias.id.AliasID;
import io.github.dsheirer.alias.id.ITetraNetworkAlias;
import io.github.dsheirer.gui.control.IntegerFormatter;
import java.util.function.BiConsumer;
import java.util.function.Function;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;

/**
 * Editor for TETRA network qualified talkgroup and radio alias identifiers (MCC, MNC and SSI)
 * @param <T> alias identifier type
 */
public class TetraIdentifierEditor<T extends AliasID & ITetraNetworkAlias> extends IdentifierEditor<T>
{
    private final TextField mMccField = new TextField();
    private final TextField mMncField = new TextField();
    private final TextField mSsiField = new TextField();
    private final TextFormatter<Integer> mMccFormatter = new IntegerFormatter(0, 1023);
    private final TextFormatter<Integer> mMncFormatter = new IntegerFormatter(0, 16383);
    private final TextFormatter<Integer> mSsiFormatter = new IntegerFormatter(0, 0xFFFFFF);
    private final Function<T,Integer> mSsiGetter;

    public TetraIdentifierEditor(String label, BiConsumer<T,Integer> mccSetter, BiConsumer<T,Integer> mncSetter,
                                 BiConsumer<T,Integer> ssiSetter, Function<T,Integer> ssiGetter)
    {
        mSsiGetter = ssiGetter;
        mMccField.setTextFormatter(mMccFormatter);
        mMncField.setTextFormatter(mMncFormatter);
        mSsiField.setTextFormatter(mSsiFormatter);
        mMccField.setPrefColumnCount(5);
        mMncField.setPrefColumnCount(6);
        mMccField.setTooltip(new Tooltip("Mobile Country Code 0 - 1023.  Zero MCC and MNC matches any network"));
        mMncField.setTooltip(new Tooltip("Mobile Network Code 0 - 16383"));
        mSsiField.setTooltip(new Tooltip("Short Subscriber Identity 1 - 16777215"));
        listen(mMccFormatter, mccSetter);
        listen(mMncFormatter, mncSetter);
        listen(mSsiFormatter, ssiSetter);
        HBox box = new HBox(5, new Label("TETRA"), new Label("MCC"), mMccField, new Label("MNC"), mMncField,
            new Label(label), mSsiField);
        box.setAlignment(Pos.CENTER_LEFT);
        getChildren().add(box);
    }

    private void listen(TextFormatter<Integer> formatter, BiConsumer<T,Integer> setter)
    {
        formatter.valueProperty().addListener((observable, oldValue, newValue) ->
        {
            T item = getItem();

            if(item != null && newValue != null && !newValue.equals(oldValue))
            {
                setter.accept(item, newValue);
                modifiedProperty().set(true);
            }
        });
    }

    @Override
    public void setItem(T item)
    {
        //Detach the previous item so that loading values doesn't modify it
        super.setItem(null);
        mMccFormatter.setValue(item != null ? item.getMcc() : null);
        mMncFormatter.setValue(item != null ? item.getMnc() : null);
        mSsiFormatter.setValue(item != null ? mSsiGetter.apply(item) : null);
        super.setItem(item);
        mMccField.setDisable(item == null);
        mMncField.setDisable(item == null);
        mSsiField.setDisable(item == null);
        modifiedProperty().set(false);
    }

    @Override
    public void save()
    {
        //Values are applied as they are edited
    }

    @Override
    public void dispose()
    {
    }
}
