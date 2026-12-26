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

package io.github.dsheirer.playlist;

import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.ObjIntConsumer;
import java.util.function.ToIntFunction;
import javafx.collections.ListChangeListener;

/**
 * Keeps the persistent unique ids (uid) of the items in a playlist model list unique and assigned.
 *
 * A uid is stored with the item in the playlist, so it stays the same across restarts, database switches, backup
 * restores and playlist exports.  The web API uses it as the item's id.  When an item is added without a uid (a new
 * item, or a playlist from an older version), or with the uid of another item in the list (a copy), it gets the next
 * unused uid: one higher than any uid seen since sdrtrunk started, so a deleted item's uid isn't reused while it runs.
 * Items already in the list keep theirs.
 *
 * @param <T> item type, for example Channel or Alias
 */
public class UidAssigner<T> implements ListChangeListener<T>
{
    private final ToIntFunction<T> mGetter;
    private final ObjIntConsumer<T> mSetter;
    private final AtomicBoolean mAssigned = new AtomicBoolean();
    private int mHighest;

    /**
     * Constructs an instance
     * @param getter of the item's uid, 0 when it has none
     * @param setter of the item's uid
     */
    public UidAssigner(ToIntFunction<T> getter, ObjIntConsumer<T> setter)
    {
        mGetter = getter;
        mSetter = setter;
    }

    @Override
    public void onChanged(Change<? extends T> change)
    {
        Set<T> added = Collections.newSetFromMap(new IdentityHashMap<>());

        while(change.next())
        {
            if(change.wasAdded())
            {
                added.addAll(change.getAddedSubList());
            }
        }

        if(!added.isEmpty())
        {
            assign(change.getList(), added);
        }
    }

    /**
     * Assigns uids to the added items of the list that have none, or that have the uid of another item.
     * @param list with all items, including the added items
     * @param added items
     */
    synchronized void assign(List<? extends T> list, Set<T> added)
    {
        Set<Integer> used = new HashSet<>();
        //The highest uid seen, so the uid of a removed item isn't given to a new item while sdrtrunk runs
        int max = mHighest;

        for(T item: list)
        {
            int uid = mGetter.applyAsInt(item);
            max = Math.max(max, uid);

            if(!added.contains(item) && uid > 0)
            {
                used.add(uid);
            }
        }

        for(T item: list)
        {
            if(added.contains(item))
            {
                int uid = mGetter.applyAsInt(item);

                if(uid <= 0 || used.contains(uid))
                {
                    uid = ++max;
                    mSetter.accept(item, uid);
                    mAssigned.set(true);
                }

                used.add(uid);
            }
        }

        mHighest = max;
    }

    /**
     * Indicates if any uid was assigned since the last call, and resets the indication.  The playlist is then saved,
     * so that the uids stay the same.
     */
    public boolean consumeAssigned()
    {
        return mAssigned.getAndSet(false);
    }
}
