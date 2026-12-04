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

import io.github.dsheirer.alias.id.AliasID;
import io.github.dsheirer.alias.id.talkgroup.Talkgroup;
import io.github.dsheirer.protocol.Protocol;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Channels build their alias lists on processing threads.  Overlap flags that the alias list sets must not fire alias
 * model change events on those threads, since the JavaFX alias editor views observe the alias model.
 */
public class AliasListOverlapThreadTest
{
    private static final String LIST = "Overlap List";

    @BeforeAll
    public static void startToolkit() throws Exception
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

    private static Alias alias(String name, int talkgroup)
    {
        Alias alias = new Alias(name);
        alias.setAliasListName(LIST);
        alias.addAliasID(new Talkgroup(Protocol.APCO25, talkgroup));
        return alias;
    }

    /**
     * Runs on the JavaFX thread and waits for it, so that earlier runLater tasks have completed.
     */
    private static void onFxThread(Runnable runnable) throws Exception
    {
        CompletableFuture<Void> done = new CompletableFuture<>();
        Platform.runLater(() -> {
            try
            {
                runnable.run();
                done.complete(null);
            }
            catch(Throwable t)
            {
                done.completeExceptionally(t);
            }
        });
        done.get(10, TimeUnit.SECONDS);
    }

    @Test
    public void buildingAliasListOffFxThreadPublishesOverlapOnFxThread() throws Exception
    {
        AliasModel model = new AliasModel();
        List<Alias> aliases = new ArrayList<>();
        aliases.add(alias("First", 100));
        aliases.add(alias("Second", 100)); //Overlaps First
        aliases.add(alias("Third", 200));
        onFxThread(() -> model.addAliases(aliases));

        List<String> changeThreads = Collections.synchronizedList(new ArrayList<>());
        onFxThread(() -> model.aliasList().addListener((ListChangeListener<Alias>)c ->
            changeThreads.add(Thread.currentThread().getName())));

        //Build the alias list on a processing thread, like a channel starting up
        CompletableFuture<AliasList> built = CompletableFuture.supplyAsync(() -> model.getAliasList(LIST));
        AliasList aliasList = built.get(10, TimeUnit.SECONDS);
        assertEquals(3, aliasList.aliases().size());

        //Let the published overlap flags reach the JavaFX thread, then check them there
        List<Boolean> overlaps = new ArrayList<>();
        onFxThread(() -> {
            for(Alias alias: aliases)
            {
                for(AliasID id: alias.getAliasIdentifiers())
                {
                    overlaps.add(id.overlapProperty().get());
                }
            }
        });

        assertEquals(List.of(true, true, false), overlaps, "overlap flags for First, Second and Third");
        assertFalse(changeThreads.isEmpty(), "overlap flags fire alias model update events");

        for(String thread: changeThreads)
        {
            assertTrue(thread.contains("JavaFX Application Thread"), "alias model change event on thread [" +
                thread + "]");
        }
    }

    @Test
    public void removingOverlappingAliasClearsOverlap() throws Exception
    {
        AliasModel model = new AliasModel();
        Alias first = alias("First", 300);
        Alias second = alias("Second", 300);
        onFxThread(() -> model.addAliases(List.of(first, second)));

        AliasList aliasList = CompletableFuture.supplyAsync(() -> model.getAliasList(LIST)).get(10, TimeUnit.SECONDS);

        //Removing one of the overlapping aliases re-validates the list, which clears the remaining alias' overlap flag
        List<Boolean> overlap = new ArrayList<>();
        onFxThread(() -> aliasList.removeAlias(second));
        onFxThread(() -> overlap.add(first.getAliasIdentifiers().get(0).overlapProperty().get()));

        assertEquals(List.of(false), overlap);
    }
}
