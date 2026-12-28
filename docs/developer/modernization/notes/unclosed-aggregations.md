# Aggregations that were never closed (`fix/unclosed-aggregations`)

When an event crosses the end of an interval, the event aggregation closes the rows of that interval
which the same run has updated. A run takes the events of about a minute. A row whose last event came
earlier in the hour isn't in that run, and the cleanup after the run has to close it. The cleanup never
found such a row.

So every running site gets rows each hour that are never closed, with or without a restart. On the test
portal the hour from 05:00 had 20 tab rows. The run that crossed 06:00 closed the 15 that it had
updated, and not the other five.

## Cause

`JpaBaseAggregationDao.findUnclosedAggregationsByDateRangeQuery` had two end dates swapped:

| Part of the range | The query compared with | It should compare with |
| --- | --- | --- |
| Outer limit of the date | the end date | the day after the end date |
| "or the time is before the end" | the day after the end date | the end date |

For an interval inside one day the outer limit was `date >= D and date < D`, which no row matches. An
interval that ends at midnight or later was found. So days and longer intervals were closed, and the
last hour of a day too. The query for the reports, `findAggregationsByDateRangeQuery`, always had the
right dates.

`JpaBaseAggregationDaoTest` now closes a minute and an hour in the middle of a day, for each of the
aggregation tables it covers. The aggregation goldens had recorded the fault: in each of the three time
zones, 21 lines about one hour's rows change from open to closed.

## Open and closed rows

The reports don't look at the flag, and the counts, averages and unique logins in an open row are
right, because each event updates them. An open row differs from a closed one in two ways:

* `DURATION` is the number of minutes until the last event, not the length of the interval. uPortal
  doesn't read this column.
* It has the working data: the running totals of the averages, and for logins and concurrent users the
  list of user names or session keys that were counted. These lists are in `UP_UNIQUE_STR`,
  `UP_UNIQUE_STR_SEGMENT` and `UP_UNIQUE_STR_SEGMENT__UIDS`. Closing a row deletes its list.

## Old rows on a site that has run for years

The fix doesn't close them. The cleanup starts at the date where it last ended, the `LAST_EVENT_DATE`
of the row `CLEAN_UNCLOSED` in `UP_EVENT_AGGR_STATUS`. On every running site that date is close to the
present. The cleanup only goes forward from there.

I checked this on a test portal with about 127,000 open hour rows from 354 days, which I had inserted.
After a restart with the fix, none of them was closed.

To have them closed, set that date back. I did that on the same portal, to 2026-01-01:

| Measured on HSQLDB | |
| --- | --- |
| Most rows closed in one transaction | 1,676 (one hour's rows), in about 1 second |
| Looking through the rest of a day | 5 to 11 seconds |
| All 354 days | 60 minutes |

* The cleanup goes forward one interval after the other. Each transaction covers 315 intervals, about a
  day, or fewer once it has closed 1,000 rows. It stores the date where it ended, and the next one
  starts there, after a restart too.
* It reads one hour's rows of a table into memory together.
* New events are stored but not aggregated until the cleanup has caught up. The 40 events that came in
  during that hour were aggregated in the next run, a minute later.
* The queries, about 340 for a day and table, took more time than the rows. HSQLDB reads every hour
  row for each hour. On PostgreSQL 16, with 6.1 million rows of five years, the same query took under
  1 ms, because it starts from the date.

I didn't run the whole cleanup on PostgreSQL. There the number of open rows should decide. If it writes
them as fast as HSQLDB did, about 2,000 a second, 1 million rows would take about 8 minutes and
20 million about 3 hours.

In normal operation the cleanup now has work after each run that crosses an interval's end. On the test
portal the next run closed 376 rows in a quarter of a second.

## Suggested LOG row

`MOD-I?`, the unclosed aggregations. The cleanup query of the event aggregation had its end dates
swapped, so many rows shorter than a day were never closed. Fixed. Rows from before are closed only if
a site sets the cleanup's date back.
