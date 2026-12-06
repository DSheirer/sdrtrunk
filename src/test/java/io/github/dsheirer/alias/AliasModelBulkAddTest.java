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

package io.github.dsheirer.alias;

import io.github.dsheirer.alias.id.talkgroup.Talkgroup;
import io.github.dsheirer.protocol.Protocol;
import java.util.ArrayList;
import java.util.List;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Bulk adds (Radio Reference "Import All Talkgroups") that create talkgroup overlaps must not corrupt the filtered and
 * sorted views that the alias editor builds over the alias model.
 */
public class AliasModelBulkAddTest
{
    private static final String LIST = "Test List";

    private static Alias alias(String name, int talkgroup)
    {
        Alias alias = new Alias(name);
        alias.setAliasListName(LIST);
        alias.addAliasID(new Talkgroup(Protocol.APCO25, talkgroup));
        return alias;
    }

    @Test
    public void bulkAddWithOverlapsKeepsViewsConsistent()
    {
        AliasModel model = new AliasModel();

        List<Alias> existing = new ArrayList<>();
        for(int x = 0; x < 50; x++)
        {
            existing.add(alias("Existing " + x, 1000 + x));
        }
        model.addAliases(existing);

        //Same views as the alias editor tab, registered after the model's own listener
        FilteredList<Alias> filtered = new FilteredList<>(model.aliasList(), a -> true);
        SortedList<Alias> sorted = new SortedList<>(filtered, (a, b) -> a.getName().compareTo(b.getName()));

        //Building the runtime alias list (as the channel and the Radio Reference editor do) caches it in the model
        model.getAliasList(LIST);

        //Import talkgroups where some overlap with existing aliases in the same list
        List<Alias> imported = new ArrayList<>();
        for(int x = 0; x < 100; x++)
        {
            imported.add(alias("Imported " + x, 1000 + (x * 2)));
        }
        model.addAliases(imported);

        assertEquals(150, model.aliasList().size());
        assertEquals(model.aliasList().size(), filtered.size(), "filtered view size");
        assertEquals(model.aliasList().size(), sorted.size(), "sorted view size");

        for(int x = 0; x < model.aliasList().size(); x++)
        {
            assertSame(model.aliasList().get(x), filtered.get(x), "filtered view entry " + x);
        }

        //Changing the predicate (selecting an alias list in the editor) re-filters the view
        assertDoesNotThrow(() -> filtered.setPredicate(a -> LIST.equals(a.getAliasListName())));
        assertEquals(150, filtered.size());
    }
}
