# Remove the portlets that web components replaced

Topic `refactor/remove-converted-portlets` in both repositories, started from uPortal `29f02cb` and
uPortal-start `835cb4c`. It builds the conversion of old definitions that MOD-I133 left open, and then
deletes seven portlets. The Search portlet was already gone, but its old definitions had no
conversion either.

## The conversion

Before this topic, neither the import nor the copy tool changed a definition of a replaced portlet.
An import of 5.17's `favorites` definition published the old portlet again. An import of 5.17's
`search` definition published a channel without a portlet.

`WebComponentConversion` (uPortal-io-types) holds the rules. It uses the JDK only, so that the copy
tool can use the same class. That is the only uPortal class on the copy tool's classpath that it
calls, and its jar is there without its dependencies.

* **Import.** `ExternalPortletDefinitionUnmarshaller` converts the definition before it stores it.
* **Copy tool.** The rule `convert-portlets` in `from-5.17.rules` sets the changed, removed and added
  rows on the table mappings before the copy. Copy and verification read the source through the
  mappings. The verification compares converted rows, in a later `--verify-only` run too.
* **In place.** `StoredPortletDefinitionConverter` converts the definitions of a database that wasn't
  copied. uPortal-start's `dataConvertPortlets` task runs it in the portal shell, in one transaction.

A setting that a component can't honor gives a warning with the fname. The conversion keeps every
preference.

## What was removed and what stays

| Portlet | Stays, and why |
| --- | --- |
| Favorites | `FavoritesUtils` (REST APIs, layout API, search), `modern-favorite.js` (options menu) |
| PopularPortlets | all its messages (the component) |
| ResetMyLayout | the `reset-user-layout` flow (User Administration), `IPersonLookupHelper.getSelf` (below) |
| SelfEditAccount | `UserAccountHelper`, `PersonFormValidator` and the `edit-account` flow (User Administration) |
| SessionTimeout | all its messages (the component) |
| UserLocale | `UserLocaleHelper` (REST API, Translator, `snooper` flow) |
| backgroundPreference | the images in `media/skins/common/backgroundImages` (the definition's data) |

Forgot Password, `reset-password`, `local-login` and Login are unchanged, and so are the
`person-lookup` and `entity-selector` flows.

Left alone on purpose:

* `IPersonLookupHelper.getSelf` has no caller in uPortal now. It is public API that a site's own flow
  may call.
* The `update-password` flow has no caller. It was dead before this topic: it creates
  `org.apereo.portal.portlets.password.AccountPasswordForm`, a class that doesn't exist (the class is
  in `portlets.account.selfedit`). It can be deleted with that package.

## Choices

* **Convert in the importer, without a 6.0 data version.** MOD-I133 proposed one with an XSLT upgrader. 5.17 exports
  version 5.0, which has an importer, so an upgrader would need a new version, schema and XSLT, and
  two copies of the rules. The importer converts files of versions 4.0, 4.3 and 5.0, and 5.17 can still
  read 6.0's exports. A new version can be added later.
* **The import doesn't create the Web Component type.** It fails with a message that says which file
  to import. A bulk import runs in parallel, and two definitions could create the type at once.
* **Unread preferences stay in the definition.** They are reported and have no effect.
* **`<webAppName>/uPortal</webAppName>` definitions aren't converted.** UPGRADING-6.0 says to change
  them first.

## Evidence

The definitions in `uPortal-io-types/src/test/resources/.../5.17` are the files of uPortal-start
`master`, which publishes uPortal 5.17.

| Check | Result |
| --- | --- |
| `WebComponentConversionTest` (io-types) | converts the nine 5.17 definitions and keeps the rest |
| `HsqldbPortletConversionTest` (db-migrate) | passes. With `convert-portlets` taken out of the rules, five of its six tests fail |
| Unit tests of io-types, api-internal, api-rest, portlets, db-migrate and webapp, and SpotBugs | pass |
| `portalInit` with the quickstart data on HSQLDB | passes |
| Import of the nine 5.17 definitions into that portal | all converted. Their exports equal those of uPortal-start's own definitions, apart from the lifecycle date. `search` and `search-launcher` differ by their old preferences and by `preferenceAttributes` in place of a fixed attribute |
| Specs of the eight components on the converted definitions | 109 passed, and 65 more for search, locale, account, password and User Administration (Chromium 1243, about 9 GB of memory available) |
| `dataConvertPortlets` on the quickstart database, with Favorites and Session Timeout put back to their old portlets | converts both. A dump of all tables before and after differs only in `UP_PORTLET_DEF` and `UP_PORTLET_DEF_PARAM`, and a second run converts none. Without the Web Component type it adds the type |
| `dataConvertPortlets` on PostgreSQL 16, on a database that 5.17.9 had created and filled | converts the three `fixture-old-*` definitions, and logs the Session Timeout logout page. A dump of its 2003 rows differs only in the three definitions and their parameters |
| The page of a user while a definition isn't converted | the channel is missing and only the log says why |
| A background channel for everyone whose default image isn't offered | shows the image to a guest and to a student. Before the fix the API dropped the image and answered 401 to guests. Both can choose another image, which stays after a reload |
| Favorites opened by a guest | lists the "News" collection of the quickstart's guest layout, without controls. Before the fix the API answered 401, for which the component says that the session has expired |
| `TableCopierReaderTest` | a driver that refuses `next()` after the last row. Before the fix the added rows failed the copy with it |
| HTTP replay | no unexplained difference in 2387 requests. Without the new entry for `scripts/session-timeout.js` it reports 6 |
| Equivalence in place, HSQLDB | 5.17.9 equals the reference, and this build equals 5.17.9 |
| Copy of the 5.17.9 HSQLDB database into 6.0 | verified, also with `--verify-only`. Its uPortal export differs from 5.17.9's by exactly `copy-6.0.diff` |

The last check found a fault that the tests with invented rows had missed: uPortal stores `_` before
each preference value, so the copy tool warned about values that are fine. The test's rows now have
the prefix.

In the nightly run 51237858059, the jobs with Oracle fail their comparison: `Copy: oracle-xe-21 to
hsqldb`, `Copy: sqlserver-2019 to oracle-23` and `In place: oracle-23`. The converted definitions
differ by exactly `copy-6.0.diff`. The other differences come from Oracle and were never recorded: two
empty activity descriptions are null, and with Oracle as the source or in place, eight `default`
profiles are in the export (MOD-I154). `Copy: mariadb-10.6 to sqlserver-2025` stops at its plan, as in
run 47533546049 of December, because `varchar` columns of the target hold windows-1252 only. The other
eight jobs that compare a database pass, `In place: sqlserver-2025` among them.

The runs of 415f7c0fe (uPortal) and 2974f6fa2 (uPortal-start):

| Workflow | Run | Result |
| --- | --- | --- |
| uPortal CI | 51237836699 | passed |
| DB integration | 51237848034 | passed |
| DB copy tool | 51237845224 | failed in `postgres,sqlserver,oracle`: SQL Server refused to drop a test database after `noNextIdAboveTheLargestLongFailsTheRun`. Run 51230222702 of the first version failed the same way, and run 38149727101 of October did in `CopyFaultIT`, before this branch. The cause isn't known, and branch `test/sqlserver-drop-in-use` looks for it |
| uPortal-start CI | 51237847433 | passed |
| Integration | 51237852002 | passed |
| HTTP replay | 51237854953 | passed |
| Migration equivalence, nightly set | 51237858059 | failed in the jobs above |

## Proposed LOG rows

| ID | Area | Finding | State |
| --- | --- | --- | --- |
| MOD-I133 (update) | Data upgrade | The conversion of definitions that belong to replaced portlets is built, for the import and the copy tool, with one class of rules. | **Fixed**. The importer converts instead of a new data version |
| MOD-I601 | Portlets | Favorites, Popular Portlets, Reset My Layout, Self-Edit Account, Session Timeout, User Locale and Background Preference are deleted. `portlet.xml` has seven portlets fewer, and `flows` three flows fewer. | **Done** |
| MOD-I602 | Portlets | The `update-password` flow has no caller and creates a class that doesn't exist. | Open. Delete it with `portlets.account.selfedit` |
