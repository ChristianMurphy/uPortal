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
package org.apereo.portal.dbmigrate.plan;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import org.apereo.portal.dbmigrate.schema.Column;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.schema.SchemaModel;
import org.apereo.portal.dbmigrate.schema.Table;
import org.springframework.jdbc.core.JdbcOperations;

/**
 * Splits the raw portal events between two runs, {@code --raw-events recent} and {@code older}, so
 * that a site can start 6.0 before its event history has arrived.
 *
 * <p>The aggregator reads the events from the date of the last one it counted on, and nothing in
 * the portal reads the ones before it. The first run copies the events from that date on, with
 * everything else, while both portals are off. The second one copies the rest while 6.0 runs. The
 * 5.17 portal stays off, so the source, and with it the date, is the same for both.
 */
public final class RawEvents {

    /** Which raw events a run copies. */
    public enum Selection {
        ALL,
        RECENT,
        OLDER
    }

    public static final String TABLE = "UP_RAW_EVENTS";

    private static final String STATUS_TABLE = "UP_EVENT_AGGR_STATUS";
    private static final DateTimeFormatter LITERAL =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");

    private RawEvents() {}

    /** Limits the raw events of the plan; the filters apply to every later read and count. */
    public static void select(
            MigrationPlan plan, Selection which, JdbcOperations source, JdbcOperations target) {
        TableMapping m = plan.table(TABLE);
        if (which == Selection.ALL) {
            return;
        }
        if (m == null) {
            plan.error("--raw-events needs " + TABLE + ", which this run doesn't copy");
            return;
        }
        // Whole seconds, because a target column may not keep the fraction
        LocalDateTime counted = lastEventDate(plan.source(), "AGGREGATION", source);
        LocalDateTime from = counted == null ? null : counted.truncatedTo(ChronoUnit.SECONDS);
        if (which == Selection.RECENT) {
            if (from == null) {
                plan.warn("The source has no aggregated events, so all raw events are copied");
                return;
            }
            m.sourceFilter(sourceTime(plan, m) + " >= " + literal(from));
            plan.warn(
                    "Raw events before "
                            + LITERAL.format(from)
                            + " (UTC) are still only in the source; copy them with"
                            + " --raw-events older once the portal runs on the target");
            return;
        }
        // The portal is running: its generators move on their own
        plan.generators().clear();
        plan.identityColumns().clear();
        if (from == null) {
            plan.error("The source has no aggregated events; --raw-events recent copied all");
            return;
        }
        String range = " < " + literal(from);
        String sourceRange = sourceTime(plan, m) + range;
        String targetRange = targetTime(plan, m) + range;
        // The portal deletes raw events in order of time, and would delete the oldest ones while
        // this run copies and verifies them
        LocalDateTime purged = lastEventDate(plan.target(), "PURGING", target);
        if (purged != null) {
            LocalDateTime keep = purged.truncatedTo(ChronoUnit.SECONDS).plusDays(1);
            sourceRange += " AND " + sourceTime(plan, m) + " >= " + literal(keep);
            targetRange += " AND " + targetTime(plan, m) + " >= " + literal(keep);
            plan.warn(
                    "Raw events before "
                            + LITERAL.format(keep)
                            + " (UTC) are not copied: the portal on the target has deleted its"
                            + " raw events up to "
                            + LITERAL.format(purged)
                            + " and reaches the next day's soon");
        }
        m.sourceFilter(sourceRange);
        m.targetFilter(targetRange);
    }

    private static String sourceTime(MigrationPlan plan, TableMapping m) {
        return plan.source().dialect().quote(time(m.source()).name());
    }

    private static String targetTime(MigrationPlan plan, TableMapping m) {
        return plan.target().dialect().quote(time(m.target()).name());
    }

    private static Column time(Table t) {
        Column c = t.column("TIMESTAMP");
        if (c == null) {
            throw new IllegalStateException(t.name() + " has no column TIMESTAMP");
        }
        return c;
    }

    private static String literal(LocalDateTime t) {
        return "{ts '" + LITERAL.format(t) + "'}";
    }

    @SuppressFBWarnings(
            value = "SQL_INJECTION_SPRING_JDBC",
            justification =
                    "Table and column names come from the database's own metadata, quoted by"
                            + " Dialect.quote and Dialect.qualify; the processing type is a constant. No row text or"
                            + " command-line text enters the SQL.")
    private static LocalDateTime lastEventDate(
            SchemaModel schema, String processingType, JdbcOperations jdbc) {
        Table t = schema.table(STATUS_TABLE);
        if (t == null) {
            return null;
        }
        Dialect d = schema.dialect();
        return jdbc.queryForObject(
                "SELECT MAX("
                        + d.quote(t.column("LAST_EVENT_DATE").name())
                        + ") FROM "
                        + d.qualify(t.name())
                        + " WHERE "
                        + d.quote(t.column("PROCESSING_TYPE").name())
                        + " = '"
                        + processingType
                        + "'",
                (rs, n) -> rs.getObject(1, LocalDateTime.class));
    }
}
