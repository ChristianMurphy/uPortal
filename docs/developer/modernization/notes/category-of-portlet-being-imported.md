# Handoff: category-of-portlet-being-imported

The branch is `fix/category-of-portlet-being-imported`, in uPortal only, from `staging/landing-30` at
`f4c4524b1`, with the commits of `fix/list-portlets-while-one-is-deleted` under it. An imported
portlet could lose its category, and nothing gave it back.

## Cause

* The groups store has its own database connection and commits at once. The portlet is saved in the
  transaction of the import. So for a short time the category has a member whose portlet nobody else
  can find.
* `PortletCategoryRegistryImpl.getChildPortlets` took such a member for a deleted portlet, and
  removed it from its categories. `/api/v4-3/dlm/portletRegistry.json`, `/api/portletList` and the
  marketplace call it. Other reads don't change a group (by searching the code).
* On landing 30, `entity-picker.spec.ts` failed because of it in the migration job from PostgreSQL to
  MariaDB (run 51282266607).
* The read has done this since UP-4657 of April 2016 (`d565b8ad9`), to clean up after deletes that
  left the category behind. `master` at `657741e9b` (5.17.10-SNAPSHOT) has the same code. I
  didn't run it.

## Fix

* A read skips a member without a portlet.
* `PortletDefinitionImporterExporter.deleteData`, the delete of the REST API, left the category, the
  permissions and the ratings. It now removes them in the same way as Portlet Administration. A
  portlet with a rating couldn't be deleted through the API before.
* A delete changes the categories under the same lock as an import.

## Evidence

* `ParentGroupsCacheTest` has a test for the read and one for the delete. Each fails without its part
  of the fix.
* On a local portal (HSQLDB, JDK 11), two sessions imported and deleted portlets for a minute, while
  four others read the registry. The builds were Portlet Administration (`-r2`) with and without
  this branch's commits.

| | Imports | Without a category | Reads that answered 500 |
| --- | --- | --- | --- |
| Before | 730 | 130 | 856 of 8438 |
| After | 734 | 0 | 0 of 6722 |

A review ran the same kind of load on landing 30's own code: 4 of 765 imported portlets had no
category before, and 0 of 1040 after. No call blocked for more than 0.4 seconds when
the same portlet was imported and deleted at once.

The answers with 500 are the fault that `fix/list-portlets-while-one-is-deleted` fixes. The specs of
Portlet Administration, the marketplace, the entity picker and import and export pass on the same build.

## Open

* A database can have members of categories whose portlet doesn't exist. Earlier deletes through the
  API left them, and a failed import leaves them too, because its category and permissions are
  already stored. They stay in the database, and a read writes a debug message for each. The lists of
  portlets skip them. `/api/entities/category/<key>.json` lists them with the name `null`.
* A delete that fails at its last step, the portlet itself, answers 500. The portlet then stays
  without its category and permissions. Portlet Administration deletes in the same order.
* A delete leaves permissions of the owner `UP_PORTLET_PUBLISH` on the portlet, such as the one for its
  configuration mode, as Portlet Administration does. The id of a deleted portlet isn't used again.

## LOG rows

| Row | Area | Issue | Proposed status |
| --- | --- | --- | --- |
| MOD-I642 | Groups | A reader of the portlet registry removed the category of a portlet that was being imported. | Fixed on `fix/category-of-portlet-being-imported`. 5.17 has the same code. |
| MOD-I643 | API | A delete of a portlet through `/api/entity` left its category and permissions, and failed for a portlet with a rating. | Fixed on the same branch. |
