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
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import org.apereo.portal.dbmigrate.Vendor;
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
 * everything else, while both portals are off. The second one copies the rest while 6.0 runs. It
 * has to be given the date that the first one printed: had the 5.17 portal run in between, its
 * aggregator would have moved the date, and the second run would delete and replace events of 6.0.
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

    /**
     * Limits the raw events of the plan; the filters apply to every later read and count.
     *
     * @param before for {@link Selection#OLDER}, the date the first run printed
     * @param now the time in UTC
     */
    public static void select(
            MigrationPlan plan,
            Selection which,
            LocalDateTime before,
            LocalDateTime now,
            JdbcOperations source,
            JdbcOperations target) {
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
            m.sourceFilter(sourceTime(plan, m) + " >= " + literal(plan.source(), from));
            plan.warn(
                    "Raw events before "
                            + LITERAL.format(from)
                            + " (UTC) are still only in the source; once the portal runs on the"
                            + " target, copy them with --raw-events older --raw-events-before "
                            + from.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
            return;
        }
        // The portal is running: its generators move on their own
        plan.generators().clear();
        plan.identityColumns().clear();
        if (from == null) {
            plan.error("The source has no aggregated events; --raw-events recent copied all");
            return;
        }
        if (!from.equals(before)) {
            plan.error(
                    "The source has counted events up to "
                            + LITERAL.format(from)
                            + " (UTC), not up to --raw-events-before "
                            + LITERAL.format(before)
                            + ". Give the date that the run with --raw-events recent printed. If"
                            + " you did, the source's portal has run again since, and this run"
                            + " could replace events of the portal on the target");
            return;
        }
        String sourceRange = sourceTime(plan, m) + " < " + literal(plan.source(), from);
        String targetRange = targetTime(plan, m) + " < " + literal(plan.target(), from);
        LocalDateTime purgeLimit = purgeLimit(plan, counted, now, source, target);
        if (purgeLimit != null) {
            LocalDateTime keep = purgeLimit.truncatedTo(ChronoUnit.SECONDS).plusDays(1);
            sourceRange += " AND " + sourceTime(plan, m) + " >= " + literal(plan.source(), keep);
            targetRange += " AND " + targetTime(plan, m) + " >= " + literal(plan.target(), keep);
            plan.warn(
                    "Raw events before "
                            + LITERAL.format(keep)
                            + " (UTC) are not copied, because the portal on the target deletes them"
                            + " within a day");
        }
        m.sourceFilter(sourceRange);
        m.targetFilter(targetRange);
    }

    /**
     * How far the portal on the target has deleted its raw events, or will have in a moment; null
     * when it deletes none. It would delete such events while this run copies and verifies them.
     *
     * <p>The portal deletes what is older than its purgeDelay, counted from the last event the
     * aggregator has counted. After the downtime the aggregator catches up, and the limit jumps by
     * as long as both portals were off. So the delay is taken from the source, and counted from
     * now.
     */
    private static LocalDateTime purgeLimit(
            MigrationPlan plan,
            LocalDateTime counted,
            LocalDateTime now,
            JdbcOperations source,
            JdbcOperations target) {
        LocalDateTime limit = lastEventDate(plan.target(), "PURGING", target);
        LocalDateTime sourcePurged = lastEventDate(plan.source(), "PURGING", source);
        if (sourcePurged != null && sourcePurged.isBefore(counted)) {
            LocalDateTime expected = now.minus(Duration.between(sourcePurged, counted));
            limit = limit == null || expected.isAfter(limit) ? expected : limit;
        }
        return limit;
    }

    /**
     * Fails the plan when a portal has run on the target since the source stopped. Resuming the
     * first copy there would replace what people changed with the source's rows.
     */
    public static void refuseUsedTarget(
            MigrationPlan plan, JdbcOperations source, JdbcOperations target) {
        LocalDateTime sourceDate = lastEventDate(plan.source(), "AGGREGATION", source);
        LocalDateTime targetDate = lastEventDate(plan.target(), "AGGREGATION", target);
        String what = "counted events up to ";
        // The aggregator starts two minutes after the portal; a sign-in is stored at once
        if (!isNewer(targetDate, sourceDate) && plan.table(TABLE) != null) {
            sourceDate = newestEvent(plan.source(), source);
            targetDate = newestEvent(plan.target(), target);
            what = "stored raw events up to ";
        }
        if (isNewer(targetDate, sourceDate)) {
            plan.error(
                    "A portal has run on the target after the source stopped: it "
                            + what
                            + LITERAL.format(targetDate)
                            + " (UTC), and the source's end at "
                            + (sourceDate == null ? "none" : LITERAL.format(sourceDate))
                            + ". --resume would replace what changed there since. To copy the rest"
                            + " of the raw events, add --raw-events older. If nobody has used the"
                            + " target yet, start over with --clear-target");
        }
    }

    /** By more than a second, because the target may keep fewer digits, and round them. */
    private static boolean isNewer(LocalDateTime target, LocalDateTime source) {
        return target != null && (source == null || target.isAfter(source.plusSeconds(1)));
    }

    private static LocalDateTime newestEvent(SchemaModel schema, JdbcOperations jdbc) {
        Table t = schema.table(TABLE);
        Column time = t == null ? null : t.column("TIMESTAMP");
        return time == null ? null : newest(schema.dialect(), t, time, null, jdbc);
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

    /**
     * The database's own literal. A driver may read JDBC's {@code {ts '...'}} in the JVM's zone,
     * where a daylight-saving change can leave the time out.
     */
    private static String literal(SchemaModel schema, LocalDateTime t) {
        return schema.vendor() == Vendor.SQLSERVER
                ? "CAST('" + t.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME) + "' AS datetime2)"
                : "TIMESTAMP '" + LITERAL.format(t) + "'";
    }

    private static LocalDateTime lastEventDate(
            SchemaModel schema, String processingType, JdbcOperations jdbc) {
        Table t = schema.table(STATUS_TABLE);
        if (t == null) {
            return null;
        }
        String condition =
                schema.dialect().quote(t.column("PROCESSING_TYPE").name())
                        + " = '"
                        + processingType
                        + "'";
        return newest(schema.dialect(), t, t.column("LAST_EVENT_DATE"), condition, jdbc);
    }

    @SuppressFBWarnings(
            value = "SQL_INJECTION_SPRING_JDBC",
            justification =
                    "Table and column names come from the database's own metadata, quoted by"
                            + " Dialect.quote and Dialect.qualify; the condition compares with a"
                            + " constant. No row text or command-line text enters the SQL.")
    private static LocalDateTime newest(
            Dialect d, Table t, Column time, String condition, JdbcOperations jdbc) {
        return jdbc.queryForObject(
                "SELECT MAX("
                        + d.quote(time.name())
                        + ") FROM "
                        + d.qualify(t.name())
                        + (condition == null ? "" : " WHERE " + condition),
                (rs, n) -> rs.getObject(1, LocalDateTime.class));
    }
}
