# The copy tool only reads its source

`SourceUnchangedIT` runs a dry run, a copy and a verification with a source account that may only read,
for each database server. It compares the source before and after each of them. UPGRADING-6.0 lists
the rights as the test grants them. The copy tool itself isn't changed.

## By hand, on databases that 5.17.9 had created and filled

The account had exactly the rights of UPGRADING-6.0. The runs used the 6.0 profile with
`--source-zone America/New_York`, so they converted three old portlet definitions and the local times.

| Source | Target | Result |
| --- | --- | --- |
| HSQLDB 2.7.4, 90 tables | HSQLDB | the dry run, the copy and the verification pass. All rows and sequences of the source are the same after each |
| PostgreSQL 16, 90 tables | MariaDB 12.3 | the same, compared with full dumps |

The account could not change a row on either server. The PostgreSQL database had no large objects, so
only `SourceUnchangedIT` covers the right to read them. `UP_RAW_EVENTS` was empty in the HSQLDB
database.
