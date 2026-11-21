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

package io.github.dsheirer.database.ageoff;

import io.github.dsheirer.database.DatabaseConfiguration;
import io.github.dsheirer.database.DatabaseManager;
import io.github.dsheirer.database.DatabaseType;
import io.github.dsheirer.database.account.AuditRecord;
import io.github.dsheirer.settings.Setting;
import io.github.dsheirer.settings.Settings;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests the web audit log age-off rule.
 */
public class AgeOffAuditTest
{
    @TempDir
    Path mTempDir;

    private Settings mSettings;
    private DatabaseManager mDatabaseManager;

    @BeforeEach
    void setUp()
    {
        clearPreferences();
        mSettings = new Settings();
        mSettings.getDirectorySettings().setDirectoryApplicationRoot(mTempDir);
        mSettings.getDatabaseSettings().setDatabaseConfiguration(new DatabaseConfiguration(DatabaseType.H2, "", 0,
            "", "ageoff_audit_test", "", ""));
        mDatabaseManager = new DatabaseManager(mSettings);
        mDatabaseManager.start();
    }

    @AfterEach
    void tearDown()
    {
        mDatabaseManager.stop();
        mSettings.getDirectorySettings().resetDirectoryApplicationRoot();
        clearPreferences();
    }

    private static void clearPreferences()
    {
        Setting.DATABASE_TYPE.with().remove();
        Setting.DATABASE_SCHEMA.with().remove();
        Setting.DATABASE_AUDIT_RULE_ENABLED.with().remove();
        Setting.DATABASE_AUDIT_RULE_DAYS.with().remove();
    }

    private void insertAudit(long time, String action) throws Exception
    {
        mDatabaseManager.submit(database -> {
            try(Connection connection = database.getConnection())
            {
                database.getAccountRepository().insertAudit(connection, new AuditRecord(0, time, "admin", action,
                    null, true, "127.0.0.1", null));
            }
            return null;
        }).get(10, TimeUnit.SECONDS);
    }

    private List<String> auditActions() throws Exception
    {
        return mDatabaseManager.submit(database -> {
            try(Connection connection = database.getConnection())
            {
                return database.getAccountRepository().listAudit(connection, null, null, null, null, null, 100)
                    .stream().map(AuditRecord::action).toList();
            }
        }).get(10, TimeUnit.SECONDS);
    }

    @Test
    void oldEntriesAreRemovedByDefault() throws Exception
    {
        long now = System.currentTimeMillis();
        insertAudit(now - TimeUnit.DAYS.toMillis(400), "old");
        insertAudit(now - TimeUnit.DAYS.toMillis(300), "recent");
        insertAudit(now, "new");

        AgeOffManager.AgeOffResult result = mDatabaseManager.getAgeOffManager().runNow().get(10, TimeUnit.SECONDS);

        assertEquals(1, result.audit());
        assertEquals(List.of("new", "recent"), auditActions());
    }

    @Test
    void daysSettingApplies() throws Exception
    {
        long now = System.currentTimeMillis();
        insertAudit(now - TimeUnit.DAYS.toMillis(10), "old");
        insertAudit(now - TimeUnit.DAYS.toMillis(2), "recent");
        mSettings.getDatabaseSettings().setAuditRuleDays(7);

        assertEquals(1, mDatabaseManager.getAgeOffManager().runNow().get(10, TimeUnit.SECONDS).audit());
        assertEquals(List.of("recent"), auditActions());
    }

    @Test
    void disabledRuleKeepsEverything() throws Exception
    {
        insertAudit(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(4000), "ancient");
        mSettings.getDatabaseSettings().setAuditRuleEnabled(false);

        assertEquals(0, mDatabaseManager.getAgeOffManager().runNow().get(10, TimeUnit.SECONDS).audit());
        assertEquals(List.of("ancient"), auditActions());
    }
}
