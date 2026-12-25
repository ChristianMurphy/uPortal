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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.apereo.portal.dbmigrate.Vendor;
import org.apereo.portal.dbmigrate.plan.MigrationPlan;
import org.apereo.portal.dbmigrate.plan.TableMapping;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.schema.ForeignKey;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * PostgreSQL checks a foreign key with a query for each row, which took half of the time to load a
 * large database. A session may leave these checks out, without any change to the schema, when it
 * has the right to. Then one query for each key checks all rows at once after the copy.
 */
@SuppressFBWarnings(
        value = "SQL_INJECTION_SPRING_JDBC",
        justification =
                "Table and column names come from the database's own metadata, quoted by"
                        + " Dialect.quote and Dialect.qualify; the other values are parameters.")
public final class PostgresForeignKeys {

    /** For one transaction: triggers don't fire, and those are what checks the keys. */
    private static final String SKIP = "SET LOCAL session_replication_role = replica";

    private PostgresForeignKeys() {}

    /**
     * Whether the copy may leave the checks out: the user has the right to, and no table has a
     * trigger of the site's, which would not fire either.
     */
    public static boolean canSkip(MigrationPlan plan, JdbcTemplate target, TransactionTemplate tx) {
        if (plan.target().vendor() != Vendor.POSTGRESQL) {
            return false;
        }
        Dialect d = plan.target().dialect();
        for (TableMapping m : plan.tables()) {
            Boolean triggers =
                    target.queryForObject(
                            "SELECT EXISTS (SELECT 1 FROM pg_trigger WHERE NOT tgisinternal"
                                    + " AND tgrelid = CAST(? AS regclass))",
                            Boolean.class,
                            d.qualify(m.target().name()));
            if (Boolean.TRUE.equals(triggers)) {
                return false;
            }
        }
        try {
            tx.executeWithoutResult(status -> target.execute(SKIP));
            return true;
        } catch (DataAccessException e) {
            return false; // no such right
        }
    }

    /** Leaves the checks out for the current transaction. */
    static void skip(JdbcTemplate target) {
        target.execute(SKIP);
    }

    /**
     * Checks every key of the plan's tables. An earlier run that stopped may have left the checks
     * out too, so this doesn't depend on whether this run did.
     *
     * @return what is wrong, by table
     */
    public static Map<TableMapping, String> violations(MigrationPlan plan, JdbcTemplate target) {
        Map<TableMapping, String> out = new LinkedHashMap<>();
        if (plan.target().vendor() != Vendor.POSTGRESQL) {
            return out;
        }
        Dialect d = plan.target().dialect();
        for (TableMapping m : plan.tables()) {
            for (ForeignKey fk : m.target().foreignKeys()) {
                List<String> conditions = new ArrayList<>();
                List<String> join = new ArrayList<>();
                for (int i = 0; i < fk.columns().size(); i++) {
                    String column = "c." + d.quote(fk.columns().get(i));
                    conditions.add(column + " IS NOT NULL");
                    join.add("p." + d.quote(fk.referencedColumns().get(i)) + " = " + column);
                }
                Long rows =
                        target.queryForObject(
                                "SELECT COUNT(*) FROM "
                                        + d.qualify(m.target().name())
                                        + " c WHERE "
                                        + String.join(" AND ", conditions)
                                        + " AND NOT EXISTS (SELECT 1 FROM "
                                        + d.qualify(fk.referencedTable())
                                        + " p WHERE "
                                        + String.join(" AND ", join)
                                        + ")",
                                Long.class);
                if (rows != null && rows > 0) {
                    out.merge(
                            m,
                            rows
                                    + " rows refer by "
                                    + fk.columns().stream().collect(Collectors.joining(", "))
                                    + " to rows that "
                                    + fk.referencedTable()
                                    + " doesn't have",
                            (a, b) -> a + "; " + b);
                }
            }
        }
        return out;
    }
}
