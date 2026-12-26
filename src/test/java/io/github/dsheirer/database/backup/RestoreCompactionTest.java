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
package io.github.dsheirer.database.backup;

import io.github.dsheirer.database.CallDatabase;
import io.github.dsheirer.database.DatabaseConfiguration;
import io.github.dsheirer.database.DatabaseType;
import io.github.dsheirer.database.call.CallRecord;
import io.github.dsheirer.database.call.CallState;
import io.github.dsheirer.database.call.RecordingState;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

/**
 * Repeated restores into an H2 database don't grow the database file (H2 keeps replaced pages until compacted).
 */
public class RestoreCompactionTest
{
    @TempDir
    Path mTempDir;

    @Test
    public void repeatedRestoresDontGrowTheH2File() throws Exception
    {
        DatabaseConfiguration config = new DatabaseConfiguration(DatabaseType.H2, "", 0, "", "sdrtrunk_probe", "", "");
        Path dbDir = mTempDir.resolve("db");
        Path file = dbDir.resolve("sdrtrunk.mv.db");
        Path backups = mTempDir.resolve("backups");
        Files.createDirectories(backups);
        Path backup;

        try(CallDatabase db = new CallDatabase(config, dbDir))
        {
            db.install();
            try(Connection c = db.getConnection())
            {
                List<CallRecord> batch = new ArrayList<>();
                for(int x = 0; x < 20000; x++)
                {
                    CallRecord call = new CallRecord();
                    call.setStartTime(x * 1000L);
                    call.setEndTime(x * 1000L + 2000);
                    call.setCallState(CallState.COMPLETE);
                    call.setProtocol("APCO25");
                    call.setSystem("Metro");
                    call.setChannel("Control");
                    call.setToId(String.valueOf(x % 500));
                    call.setToValue((long)(x % 500));
                    call.setFromId("5551212");
                    call.setAliasList("Metro");
                    call.setRecordingState(RecordingState.NONE);
                    batch.add(call);
                }
                db.getCallRepository().insertBatch(c, batch);
            }
            long loaded = Files.size(file);
            backup = BackupManager.writeBackup(db, backups, null, System.currentTimeMillis()).path();

            for(int x = 1; x <= 3; x++)
            {
                BackupManager.restore(db, backup, s -> {});
                assertTrue(Files.size(file) <= loaded, "Restore " + x + " grew the database file from " + loaded +
                    " to " + Files.size(file));
            }

            assertEquals(20000, db.getCallCount());
        }
    }
}
