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
package io.github.dsheirer.module.decode.opensky;

import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.alias.id.AliasID;
import io.github.dsheirer.alias.id.radio.Radio;
import io.github.dsheirer.alias.id.radio.RadioRange;
import io.github.dsheirer.alias.id.talkgroup.Talkgroup;
import io.github.dsheirer.alias.id.talkgroup.TalkgroupRange;
import io.github.dsheirer.gui.playlist.alias.identifier.RadioIdEditor;
import io.github.dsheirer.gui.playlist.alias.identifier.RadioIdRangeEditor;
import io.github.dsheirer.gui.playlist.alias.identifier.TalkgroupEditor;
import io.github.dsheirer.gui.playlist.alias.identifier.TalkgroupRangeEditor;
import io.github.dsheirer.module.decode.opensky.identifier.OpenSkyRadioIdentifier;
import io.github.dsheirer.module.decode.opensky.identifier.OpenSkyTalkgroupIdentifier;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.settings.Settings;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** OpenSky talkgroup and radio aliases, and their editors. */
class OpenSkyAliasTest
{
    @BeforeAll
    static void startToolkit() throws Exception
    {
        //Run without a display
        System.setProperty("glass.platform", "Headless");
        System.setProperty("prism.order", "sw");
        CompletableFuture<Void> started = new CompletableFuture<>();

        try
        {
            Platform.startup(() -> started.complete(null));
        }
        catch(IllegalStateException e)
        {
            started.complete(null); //Already started
        }

        started.get(10, TimeUnit.SECONDS);
    }

    @Test
    void aliasesMatch()
    {
        AliasList list = new AliasList("DART");
        Alias dispatch = alias(list, "Rail", new Talkgroup(Protocol.OPENSKY, 2101));
        Alias other = alias(list, "Other", new TalkgroupRange(Protocol.OPENSKY, 4200, 4299));
        Alias unit = alias(list, "SPR-0376", new Radio(Protocol.OPENSKY, 2000376));
        Alias agency = alias(list, "Agency 726", new RadioRange(Protocol.OPENSKY, 7260000, 7269999));
        assertEquals(List.of(dispatch), list.getAliases(new OpenSkyTalkgroupIdentifier(2101)));
        assertEquals(List.of(other), list.getAliases(new OpenSkyTalkgroupIdentifier(4201)));
        assertTrue(list.getAliases(new OpenSkyTalkgroupIdentifier(2113)).isEmpty());
        assertEquals(List.of(unit), list.getAliases(OpenSkyRadioIdentifier.createFrom("2142000376")));
        assertEquals(List.of(agency), list.getAliases(OpenSkyRadioIdentifier.createFrom("2147263003")));
        assertTrue(list.getAliases(OpenSkyRadioIdentifier.createFrom("2142150059")).isEmpty());
    }

    private static Alias alias(AliasList list, String name, AliasID id)
    {
        assertTrue(id.isValid(), id.toString());
        Alias alias = new Alias(name);
        alias.addAliasID(id);
        list.addAlias(alias);
        return alias;
    }

    @Test
    void validRangesAndFormats()
    {
        assertTrue(new Radio(Protocol.OPENSKY, 9999999).isValid());
        assertFalse(new Radio(Protocol.OPENSKY, 10000000).isValid());
        assertFalse(new Radio(Protocol.OPENSKY, 0).isValid());
        assertTrue(new Talkgroup(Protocol.OPENSKY, 65535).isValid());
        assertFalse(new Talkgroup(Protocol.OPENSKY, 65536).isValid());
        assertTrue(new Radio(Protocol.OPENSKY, 2000376).toString().contains("2000376"));
        Settings settings = new Settings();
        assertEquals("2101", settings.getTalkgroupFormatSettings().format(new OpenSkyTalkgroupIdentifier(2101)));
        assertEquals("214-200-0376",
            settings.getTalkgroupFormatSettings().format(OpenSkyRadioIdentifier.createFrom("2142000376")));
    }

    @Test
    void editorsShowAndChangeValues() throws Exception
    {
        CompletableFuture<Void> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try
            {
                Settings settings = new Settings();
                Radio radio = new Radio(Protocol.OPENSKY, 2000376);
                RadioIdEditor radioEditor = new RadioIdEditor(settings);
                radioEditor.setItem(radio);
                edit(radioEditor, List.of("2000376"), List.of("7263003"));
                assertEquals(7263003, radio.getValue());

                RadioRange radios = new RadioRange(Protocol.OPENSKY, 2000000, 2009999);
                RadioIdRangeEditor radioRangeEditor = new RadioIdRangeEditor(settings);
                radioRangeEditor.setItem(radios);
                edit(radioRangeEditor, List.of("2000000", "2009999"), List.of("2150000", "2159999"));
                assertEquals(2150000, radios.getMinRadio());
                assertEquals(2159999, radios.getMaxRadio());

                Talkgroup talkgroup = new Talkgroup(Protocol.OPENSKY, 2101);
                TalkgroupEditor talkgroupEditor = new TalkgroupEditor(settings);
                talkgroupEditor.setItem(talkgroup);
                edit(talkgroupEditor, List.of("2101"), List.of("2113"));
                assertEquals(2113, talkgroup.getValue());

                TalkgroupRange talkgroups = new TalkgroupRange(Protocol.OPENSKY, 2100, 2199);
                TalkgroupRangeEditor talkgroupRangeEditor = new TalkgroupRangeEditor(settings);
                talkgroupRangeEditor.setItem(talkgroups);
                edit(talkgroupRangeEditor, List.of("2100", "2199"), List.of("4200", "4299"));
                assertEquals(4200, talkgroups.getMinTalkgroup());
                assertEquals(4299, talkgroups.getMaxTalkgroup());
                result.complete(null);
            }
            catch(Throwable t)
            {
                result.completeExceptionally(t);
            }
        });
        result.get(30, TimeUnit.SECONDS);
    }

    /** Checks the text of the editor's fields, then changes the maximum first, so that a range stays valid. */
    private static void edit(Parent editor, List<String> expected, List<String> changed)
    {
        List<TextField> fields = new ArrayList<>();
        find(editor, fields);
        assertEquals(expected, fields.stream().map(TextField::getText).toList());

        for(int x = fields.size() - 1; x >= 0; x--)
        {
            fields.get(x).setText(changed.get(x));
            fields.get(x).commitValue();
        }
    }

    private static void find(Parent parent, List<TextField> fields)
    {
        for(Node node : parent.getChildrenUnmodifiable())
        {
            if(node instanceof TextField field)
            {
                fields.add(field);
            }
            else if(node instanceof Parent child)
            {
                find(child, fields);
            }
        }
    }
}
