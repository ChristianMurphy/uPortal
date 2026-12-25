package org.apereo.portal.dbmigrate.copy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.apereo.portal.dbmigrate.plan.ColumnMapping;
import org.apereo.portal.dbmigrate.plan.MigrationPlan;
import org.apereo.portal.dbmigrate.plan.TableMapping;
import org.apereo.portal.dbmigrate.plan.TablePart;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.schema.ForeignKey;
import org.apereo.portal.dbmigrate.schema.Names;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@code --clear-target}: deletes the rows of every table the run will load, children first, in one
 * transaction, so a schema created by {@code dataInit} can serve as the empty target. Generator
 * tables and tables the run does not load are left alone.
 */
public final class TargetCleaner {

    private TargetCleaner() {}

    /** Deletes the rows and returns how many were deleted. */
    public static long clear(MigrationPlan plan, JdbcTemplate target, TransactionTemplate tx) {
        List<TablePart> all = new ArrayList<>();
        plan.tables().forEach(m -> all.add(TablePart.whole(m)));
        return clear(plan, all, target, tx);
    }

    /**
     * Deletes the rows of some parts of the plan's tables.
     *
     * @param parts in load order, parents first
     */
    static long clear(
            MigrationPlan plan,
            List<TablePart> parts,
            JdbcTemplate target,
            TransactionTemplate tx) {
        Dialect d = plan.target().dialect();
        List<TablePart> reversed = new ArrayList<>(parts);
        Collections.reverse(reversed);
        Set<String> cleared = new HashSet<>();
        for (TablePart p : reversed) {
            TableMapping m = p.table();
            cleared.add(m.target().key());
            for (ColumnMapping cm : m.columns()) {
                if (cm.pair().target().postgresLargeObject()) {
                    PostgresLargeObjects.unlink(
                            target,
                            tx,
                            d.qualify(m.target().name()),
                            cm.pair().target(),
                            p.targetCondition(d),
                            d);
                }
            }
        }
        Long deleted =
                tx.execute(
                        status -> {
                            // Self-references and cycles first, or MySQL refuses row by row
                            for (TableMapping m : plan.tables()) {
                                for (ForeignKey fk : m.deferredForeignKeys()) {
                                    if (!cleared.contains(Names.key(fk.referencedTable()))) {
                                        continue;
                                    }
                                    List<String> sets = new ArrayList<>();
                                    for (String col : fk.columns()) {
                                        sets.add(d.quote(col) + " = NULL");
                                    }
                                    target.update(
                                            "UPDATE "
                                                    + d.qualify(m.target().name())
                                                    + " SET "
                                                    + String.join(", ", sets));
                                }
                            }
                            long n = 0;
                            for (TablePart p : reversed) {
                                String condition = p.targetCondition(d);
                                n +=
                                        target.update(
                                                "DELETE FROM "
                                                        + d.qualify(p.table().target().name())
                                                        + (condition == null
                                                                ? ""
                                                                : " WHERE " + condition));
                            }
                            return n;
                        });
        return deleted == null ? 0 : deleted;
    }
}
