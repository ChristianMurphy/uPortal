# Shorter downtime for the copy migration

Branch `perf/db-migrate-parts` in uPortal and uPortal-start. A site copies its 5.17 database into a
new 6.0 one while the portal is off. This note has the measurement for a large campus, what was
built from it, and what was dropped.

## How it was measured

One machine with 4 cores and 15 GB ran PostgreSQL 16 (source), the target and the tool, so CPU was
the limit and there was no network in between. The servers had 2 GB of buffers and kept their default
durability. The data comes from `tests/db/gindex/generate.py` in uPortal-start at scale 1, with 100,000
people and 2 years of statistics, with one change. The raw events each have a large object of their own, as
5.17 stores them. The generator lets counted events share one per type. `UP_UNIQUE_STR` and its
segments aren't generated.

Seconds, with `--threads 4` and a 512 MB heap. Every run ended with all tables verified.

| Data | Target | Copy, one step per table | Copy in parts | Verify, one step per table | Verify in parts |
| --- | --- | ---: | ---: | ---: | ---: |
| All but raw events, 16.87M rows | PostgreSQL 18 | 887 | 395 | 98 | 64 |
| All but raw events, 16.87M rows | MariaDB 12.3 | 290 | 163 | 87 | 74 |
| 1M raw events | PostgreSQL 18 | 122 | | 39 | |
| 4M raw events | PostgreSQL 18 | 553 | 150 | 163 | 108 |
| 1M raw events | MariaDB 12.3 | 63 | | 38 | |
| 4M raw events | MariaDB 12.3 | 279 | 84 | 161 | 55 |

The tool's heap never passed 302 MiB. Before the copy, `dataInit` took 98 s on PostgreSQL and 117 s on
MariaDB, and the first start of the portal 43 s and 46 s.

Calculated from the 4M rate, 155M raw events take 5.9 hours to copy into PostgreSQL 18 with one step
per table and 1.6 hours in parts, plus 1.8 and 1.2 hours to verify. These are lower bounds. Four
times the events took 4.5 times as long, and the indexes of 155M rows may not fit in memory, which
this machine couldn't show.

## Time per step

* `UP_PORTLET_EXEC_AGGR` took 830 of the 887 seconds on one connection.
* For 1M raw events into PostgreSQL the tool waited 72 s for the target and 39 s for the source, which
  reads one large object per row. The tool's own work was the other 10 %.
* On PostgreSQL, foreign key checks took about 60 % of the time of the two largest statistics tables
  (300,000 rows of each: 64 s, and 25 s without the foreign keys). On MariaDB they took 11 %.
* Of the server's time to insert raw events, 76 % went to large objects, 19 % to the six secondary
  indexes and 5 % to the table.

## What was dropped

* **Foreign key checks off during the load.** PostgreSQL allows it only to a superuser, or it takes
  DDL. Parts gain as much.
* **Multi-row INSERT rewriting** in the PostgreSQL driver gained 12 %.
* **Dropping and creating the indexes** changes the schema for the time of the copy.
* **Raw events before the shutdown.** Events arrive, the purge deletes some and the aggregator changes
  their flags while the 5.17 portal runs. The old rows would have to be compared again during the
  downtime. After the shutdown the source doesn't change any more.

## The first copy, phase by phase

On the same machine and data as above, without raw events (16.87M rows). One run
each, and two runs of the same code differed by 10 %. All times are in seconds. Every completed run verified all tables.

| Target | Copy | Verify | Largest table | Second |
| --- | ---: | ---: | ---: | ---: |
| PostgreSQL 18 | 416 | 62 | 206 | 153 |
| MariaDB 12.3 | 178 | 68 | 88 | 70 |
| SQL Server 2025 | 439 | 62 | 191 | 187 |

`UP_PORTLET_EXEC_AGGR` is the largest table and `UP_SEARCH_REQ_AGGR` the second. Reading the source was never the
limit, and planning and the generators took a few seconds.

| Into PostgreSQL 18, copy only | Seconds |
| --- | ---: |
| Before | 416 |
| `synchronous_commit=off`, and in all rows below | 398 |
| Batches of 10,000 rows | 379 |
| 8 threads on 4 cores | 375 |
| COPY | 294 |
| No foreign key checks for each row | 184 |
| No foreign key checks for each row, COPY | 127 |
| Indexes and foreign keys created after a load with COPY | 77 + 33 |

| Into MariaDB 12.3, copy only | Seconds |
| --- | ---: |
| Before | 178 |
| `foreign_key_checks` and `unique_checks` off, and in all rows below | 158 |
| Batches of 10,000 rows | 142 |
| `LOAD DATA`, batches of 10,000 rows | 145 |
| Indexes and foreign keys created after the load | 75 + 55 |

Built from this, copy and verify together:

| Target | Before | After |
| --- | ---: | ---: |
| PostgreSQL 18, superuser | 481 | 189 |
| PostgreSQL 18, a user without the right to leave the checks out | 481 | 346 |
| MariaDB 12.3 (only the verification changed) | 248 | 210 |

* **Foreign keys.** `session_replication_role = replica` for the transaction of each chunk. Triggers don't
  fire then, and those check the keys. After the copy one query per key looks for rows without a
  parent, which took 3 s for all 92. The setting also turns off triggers and rules of a site, and the
  check of a deferrable unique key. A table with one of these keeps the checks for each row on.
* **COPY**, a chunk at a time. It ignores rules and doesn't convert between types. So INSERT still
  loads tables with large objects, with a rule or with a column of another type than the value.
* **Doubles** are verified by their bytes instead of 15 digits of text, except with Oracle.

Not built:

* **Indexes and foreign keys after the load** would save another 20 s on PostgreSQL and 50 s on MariaDB.
  The schema changes for the time of the copy, and a crash leaves it that way.
* **MariaDB's session settings and `LOAD DATA`** gained no more than two runs differ. With `unique_checks`
  off, InnoDB may miss a duplicate key. One `LOAD DATA` for a whole table took 98 s for the two largest
  ones, but such a table can't be copied in parts or resumed.
* **SQL Server's bulk copy** in its driver was no faster, failed when parts of a table ran in parallel, and
  can't write identity columns. The server's process crashed during that run, for a reason not looked
  into.

## Rehearsal of the whole path

The campus with 4M raw events, from PostgreSQL 16 to 18:

1. `--raw-events recent`, killed with SIGKILL after 150 s, had left 5.77M rows in the target.
2. The same with `--resume` kept 5.37M of them, cleared 402,000 rows of unfinished parts and ended with
   every row verified after 442 s. It copied the 7,027 raw events that weren't counted yet.
3. The 6.0 portal started on the target, and `student` and `admin` signed in.
4. `--raw-events older` copied 3,992,973 events in 180 s and verified them in 131 s while the portal
   ran. Sign-ins took 1.1 to 1.5 s meanwhile. The portal counted the recent events and purged up
   to 25 November (`purgeDelay=P30D`) in that time.

142 of the recent events ended with `ERROR_AGGR`. They have the same bytes on both sides. The generator
writes a field `responseStatus` into `PortletResourceExecutionEvent`, and that class doesn't have it.

## Limits

* A table is split only by a primary key of one integer column. All large 5.17 tables have one.
* When one key lies far away from the others, the rest can end up in few parts. The copy is still
  complete, and slower.
* `--raw-events older` skips the events that the target's portal deletes within a day. It takes the
  `purgeDelay` from how far the source had purged. A target with a shorter one deletes more, and then
  the check fails although nothing is wrong. A later `--resume` recovers.
* Without its table `UP_DB_MIGRATE`, or when 6.0 was started after a first copy that never finished,
  `--resume` and `--raw-events older` recognize a used target only by
  its newest raw event, which has to exist in the source. A portal that stored none, or whose events
  are all purged, isn't recognized that way. An idle portal purges them all: its aggregator moves its
  date on without events, and the purge follows an hour behind (`purgeDelay`). The dates of the
  statistics and events are compared as well, and they miss a target when the 5.17 portal ran again
  later. `--clear-target` has only the dates.
* `dataInit` doesn't drop `UP_DB_MIGRATE`. A target made new with `dataInit` in the same database is still
  refused, and needs an empty database.
* A target whose first start was later than the source's last event, such as in a rehearsal with an
  old backup and in G-migrate, needs `--discard-target-changes`.

## The tool's table

The first version read the split date from the source in both runs. If someone starts the 5.17 portal
again after 6.0 is live, its aggregator moves that date on, and `--raw-events older --clear-target`
would delete events of 6.0. The second version printed the date, and the site had to give it to the
second run, because no 5.17 table has a place for it that the portal and the verification ignore. The
owner then agreed to a table of the tool's own (ADR 0008).

`UP_DB_MIGRATE` has a row per copy, `FIRST` and `OLDER_RAW_EVENTS`, with `STARTED_AT`, `FINISHED_AT`,
`RAW_EVENTS_FROM`, `RUN_ID` and `COPIED_TABLES`. The dates are ISO text in UTC, so no database rounds or
shifts them. A row is written before the copy changes anything else. `FINISHED_AT` follows when
everything the run had to do has passed, which with `--no-verify` leaves out the verification.

* Planning can take minutes. Before a run writes its row, it locks the table's rows and reads them
  again, and it stops when another run has changed them. It sets `FINISHED_AT` only on a row with its
  own `RUN_ID`. It checks for that row in each transaction that deletes, before each part it copies and
  before the generators, so a run that someone took for dead stops soon after another one starts.
* `COPIED_TABLES` is the number of tables and a hash of their names. A run with other tables can't go on
  with an unfinished copy, because finishing it would hide that the other tables are incomplete.
* A finished copy is one that people may have used. So `--verify-only` doesn't report `SUCCESS` for
  an unfinished one: whoever reads `SUCCESS` starts the portal.

Dates in the SQL are each database's own literals. With JDBC's `{ts '...'}`, MySQL's driver read a time
that a daylight-saving change leaves out in the JVM's zone as another one. The copy then missed
events and still reported success. `CopyFaultIT` covers it.

## LOG rows (MOD-I835 to MOD-I837, MOD-I844 to MOD-I847)

| ID | Area | What | State |
| --- | --- | --- | --- |
| MOD-I835 | Data upgrade | The copy tool copied each table on one connection. A large campus waited 830 s of an 887 s copy for `UP_PORTLET_EXEC_AGGR`. | **Fixed** (`perf(db-migrate)`): tables above 250,000 rows are copied and verified in key ranges. 395 s on 4 cores (`notes/db-migrate-downtime.md`). |
| MOD-I836 | Data upgrade | `--clear-target` failed on a PostgreSQL target that held a copy of many raw events ("out of shared memory"), because it unlinked every large object in one transaction. It is also what the tool advised after a failed copy. | **Fixed** (`fix(db-migrate)`). `CopyFaultIT` fails before the fix. |
| MOD-I837 | Data upgrade | `--clear-target` deleted `UP_PERSON_DIR` at 9.8 ms per row on PostgreSQL, because `UP_PERSON_ATTR` had no index on its foreign key. | **Fixed** (`perf(db-migrate)`): one TRUNCATE. 6.0 has the index since landing 48 (MOD-D73). |
| MOD-I844 | Data upgrade | A failed copy had to start over. | **Built** (`feat(db-migrate)`): `--resume`. |
| MOD-I845 | Data upgrade | Raw events kept the portal off for hours although 6.0 doesn't read the old ones. | **Built** (`feat(db-migrate)`): `--raw-events recent`, then `older` while 6.0 runs. |
| MOD-I846 | Data upgrade | The copy tool's closed connection pool could leave a connection open until the process ended, because Spring's data source reports a login timeout of 0. On SQL Server the tests then failed to drop their databases ("currently in use"). | **Fixed** (`fix(db-migrate)`). `DataSourcesTest` fails before the fix. |
| MOD-I847 | Data upgrade | Nothing told the copy tool that a copy had finished, so a repeated command could replace what people had changed in 6.0 when the portal was idle and 5.17 ran again later. | **Built** (`feat(db-migrate)`): one table of the tool's own, `UP_DB_MIGRATE`, agreed by the owner. The second raw events run takes its date from it. |

## Proposed LOG rows (MOD-I860)

| ID | Area | What | State |
| --- | --- | --- | --- |
| MOD-I860 | Data upgrade | Most of the time to copy into PostgreSQL went into a foreign key check for each row and into single INSERTs. | **Fixed** (`perf(db-migrate)`): the keys are checked once after the copy, and rows arrive with COPY. The verification compares doubles by their bits. 189 s instead of 481 s for the campus without raw events (`notes/db-migrate-downtime.md`). |
