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
import java.util.concurrent.CountDownLatch;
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

    /**
     * The overlap flags of an alias list built on a processing thread are queued on the JavaFX thread.  If the JavaFX
     * thread clears a flag before that queued publish runs, the publish must not set it back.
     */
    @Test
    public void queuedOverlapPublishDoesNotOverrideNewerState() throws Exception
    {
        AliasModel model = new AliasModel();
        Alias first = alias("First", 400);
        Alias second = alias("Second", 400); //Overlaps First
        onFxThread(() -> model.addAliases(List.of(first, second)));

        //Keep the JavaFX thread busy so the build's publish queues up behind this task, which then deletes the
        //overlapping alias and clears the remaining alias' flag before that publish runs
        CountDownLatch built = new CountDownLatch(1);
        CompletableFuture<Void> removed = new CompletableFuture<>();
        Platform.runLater(() -> {
            try
            {
                built.await(10, TimeUnit.SECONDS);
                model.removeAlias(second);
                removed.complete(null);
            }
            catch(Throwable t)
            {
                removed.completeExceptionally(t);
            }
        });

        //Build the alias list on a processing thread, like a channel starting up: queues overlap = true for both
        CompletableFuture.supplyAsync(() -> model.getAliasList(LIST)).get(10, TimeUnit.SECONDS);
        built.countDown();
        removed.get(10, TimeUnit.SECONDS);

        List<Boolean> overlap = new ArrayList<>();
        onFxThread(() -> overlap.add(first.getAliasIdentifiers().get(0).overlapProperty().get()));
        assertEquals(List.of(false), overlap, "the overlap flag cleared by the deletion stays cleared");
    }

    /**
     * While the alias model builds an alias list, overlap flags are held so that no update events reach the list's
     * aliases on the JavaFX thread before the list is complete.
     */
    @Test
    public void overlapFlagsAreHeldUntilReleased() throws Exception
    {
        AliasList aliasList = new AliasList(LIST);
        Alias first = alias("First", 500);
        Alias second = alias("Second", 500);

        aliasList.holdOverlapUpdates();
        aliasList.addAlias(first);
        aliasList.addAlias(second);

        List<Boolean> overlaps = new ArrayList<>();
        onFxThread(() -> {
            overlaps.add(first.getAliasIdentifiers().get(0).overlapProperty().get());
            overlaps.add(second.getAliasIdentifiers().get(0).overlapProperty().get());
        });
        assertEquals(List.of(false, false), overlaps, "nothing is published while held");

        aliasList.releaseOverlapUpdates();
        overlaps.clear();
        onFxThread(() -> {
            overlaps.add(first.getAliasIdentifiers().get(0).overlapProperty().get());
            overlaps.add(second.getAliasIdentifiers().get(0).overlapProperty().get());
        });
        assertEquals(List.of(true, true), overlaps, "held flags are published when released");
    }

    /**
     * Channels build alias lists on processing threads while the JavaFX thread adds aliases, for example during a
     * Radio Reference import.  Building must not fail, and every alias must end up in the list.
     */
    @Test
    public void buildingAliasListWhileAliasesAreAddedMissesNothing() throws Exception
    {
        int lists = 20;
        int aliasesPerList = 300;
        AliasModel model = new AliasModel();

        for(int list = 0; list < lists; list++)
        {
            String name = "Race " + list;
            CountDownLatch adding = new CountDownLatch(1);

            CompletableFuture<Void> adds = new CompletableFuture<>();
            Platform.runLater(() -> {
                try
                {
                    for(int x = 0; x < aliasesPerList; x++)
                    {
                        Alias alias = new Alias("Alias " + x);
                        alias.setAliasListName(name);
                        alias.addAliasID(new Talkgroup(Protocol.APCO25, x));
                        model.addAlias(alias);

                        if(x == aliasesPerList / 2)
                        {
                            adding.countDown();
                        }
                    }

                    adds.complete(null);
                }
                catch(Throwable t)
                {
                    adds.completeExceptionally(t);
                }
            });

            //Build the list on a processing thread while the JavaFX thread is still adding aliases to it
            CompletableFuture<AliasList> built = CompletableFuture.supplyAsync(() -> {
                try
                {
                    adding.await(10, TimeUnit.SECONDS);
                }
                catch(InterruptedException e)
                {
                    throw new IllegalStateException(e);
                }

                return model.getAliasList(name);
            });

            AliasList aliasList = built.get(10, TimeUnit.SECONDS);
            adds.get(10, TimeUnit.SECONDS);

            List<Integer> size = new ArrayList<>();
            onFxThread(() -> size.add(aliasList.aliases().size()));
            assertEquals(List.of(aliasesPerList), size, "aliases in list [" + name + "]");
        }
    }
}
