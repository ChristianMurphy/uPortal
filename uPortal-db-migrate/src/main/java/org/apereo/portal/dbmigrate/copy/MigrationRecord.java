/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.dbmigrate.copy;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import org.apereo.portal.dbmigrate.Vendor;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.schema.SchemaModel;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * What this tool has done to a target, kept there in a table of its own, {@value
 * SchemaModel#RECORD_TABLE}. It says whether the first copy has finished, after which people may
 * have used the portal on the target, and where that copy split the raw events.
 *
 * <p>The portal doesn't know the table, and no plan contains it. Its dates are text, so that no
 * database rounds them or moves them to another zone.
 */
@SuppressFBWarnings(
        value = "SQL_INJECTION_SPRING_JDBC",
        justification =
                "The table's name is a constant or comes from the database's own metadata, quoted"
                        + " by Dialect.qualify; every value is a parameter.")
public final class MigrationRecord {

    /** The two copies of a migration. The constants' names are stored. */
    public enum Copy {
        /** Everything, or everything but the older raw events. */
        FIRST,
        /** {@code --raw-events older}. */
        OLDER_RAW_EVENTS
    }

    private record Entry(String finished, LocalDateTime rawEventsFrom) {}

    private final Dialect dialect;
    private final JdbcTemplate jdbc;
    private String table;
    private final Map<Copy, Entry> entries = new EnumMap<>(Copy.class);

    private MigrationRecord(SchemaModel target, JdbcTemplate jdbc) {
        this.dialect = target.dialect();
        this.jdbc = jdbc;
        this.table = target.recordTable();
    }

    public static MigrationRecord read(SchemaModel target, JdbcTemplate jdbc) {
        MigrationRecord r = new MigrationRecord(target, jdbc);
        if (r.table != null) {
            jdbc.query(
                    "SELECT COPY_NAME, FINISHED_AT, RAW_EVENTS_FROM FROM "
                            + r.dialect.qualify(r.table),
                    rs -> {
                        String from = rs.getString(3);
                        r.entries.put(
                                Copy.valueOf(rs.getString(1)),
                                new Entry(
                                        rs.getString(2),
                                        from == null ? null : LocalDateTime.parse(from)));
                    });
        }
        return r;
    }

    /** Whether the target has a record of the first copy, finished or not. */
    public boolean hasFirstCopy() {
        return entries.containsKey(Copy.FIRST);
    }

    /**
     * Whether people may have used the target: the first copy has finished, or one of the older raw
     * events has begun.
     */
    public boolean mayBeInUse() {
        Entry first = entries.get(Copy.FIRST);
        return first != null && first.finished() != null
                || entries.containsKey(Copy.OLDER_RAW_EVENTS);
    }

    /** The date from which the first copy has the raw events, in UTC; null when it didn't split. */
    public LocalDateTime rawEventsFrom() {
        Entry e = entries.get(Copy.FIRST);
        return e == null ? null : e.rawEventsFrom();
    }

    /** Notes that a copy begins, before it changes anything else in the target. */
    public void start(Copy copy, LocalDateTime rawEventsFrom, Instant now, TransactionTemplate tx) {
        if (table == null) {
            String name =
                    dialect.vendor() == Vendor.POSTGRESQL
                            ? SchemaModel.RECORD_TABLE.toLowerCase(Locale.ROOT)
                            : SchemaModel.RECORD_TABLE;
            jdbc.execute(
                    "CREATE TABLE "
                            + dialect.qualify(name)
                            + " (COPY_NAME VARCHAR(30) NOT NULL PRIMARY KEY,"
                            + " STARTED_AT VARCHAR(30) NOT NULL, FINISHED_AT VARCHAR(30),"
                            + " RAW_EVENTS_FROM VARCHAR(30))");
            table = name;
        }
        tx.executeWithoutResult(
                status -> {
                    if (copy == Copy.FIRST) {
                        jdbc.update("DELETE FROM " + dialect.qualify(table));
                    } else {
                        jdbc.update(
                                "DELETE FROM " + dialect.qualify(table) + " WHERE COPY_NAME = ?",
                                copy.name());
                    }
                    jdbc.update(
                            "INSERT INTO "
                                    + dialect.qualify(table)
                                    + " (COPY_NAME, STARTED_AT, RAW_EVENTS_FROM) VALUES (?, ?, ?)",
                            copy.name(),
                            text(now),
                            rawEventsFrom == null ? null : rawEventsFrom.toString());
                });
    }

    /** Notes that a copy is complete, after everything else. */
    public void finish(Copy copy, Instant now, TransactionTemplate tx) {
        tx.executeWithoutResult(
                status ->
                        jdbc.update(
                                "UPDATE "
                                        + dialect.qualify(table)
                                        + " SET FINISHED_AT = ? WHERE COPY_NAME = ?",
                                text(now),
                                copy.name()));
    }

    private static String text(Instant t) {
        return t.truncatedTo(ChronoUnit.SECONDS).toString();
    }
}
