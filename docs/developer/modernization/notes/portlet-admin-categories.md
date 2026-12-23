# Handoff: portlet-admin-categories

The branch is `fix/portlet-admin-categories`, in uPortal only, from `feat/uportal-6` at
`29f02cbd4`. Portlet Administration showed the old category after an administrator had chosen
another one for a published portlet.

## Cause

The new category was sent to the database. The portal then read the old one from its caches, for
several minutes. The fault is in the groups code that every tool uses, so a new page would have it
too. These caches store the groups that an entity, such as a portlet, belongs to:

| Cache | Fault | Since |
| --- | --- | --- |
| `GroupMemberImpl.parentGroups` | An entity has two identifiers. The groups are stored under one and were removed under the other | 5.0.0 (`49f3c3e07`, first in 5.0.0-M4) |
| `RDBMEntityGroupStore.parentGroupEntity` and `parentGroupEntityGroup` | The store kept an entry when a group's members changed | 5.15.0 (`13476cd9b`) |

Each entry lives for 300 seconds. Upstream `master` at `45f199c30` has the same code. I didn't run
it.

Changed groups of a portlet were stored at once because they are permissions, which don't use these
caches.

## Fix

* `GroupMemberImpl` removes the entry under the identifier that stored it.
* `RDBMEntityGroupStore` removes the entries of the members that `update` and `updateMembers` added
  or removed, once the change is committed.

## Evidence

* The new tests in `RDBMSEntityGroupStoreTest`, each seen to fail without the fix.
* On a local portal (HSQLDB, JDK 11, Chromium 1243) the test "doesn't store another category
  (defect)" of `entity-picker.spec.ts` passed before the fix. With the fix, the portlet has
  `Library` and no longer `Development` right after Save. The other specs of the picker, Portlet
  Administration and Groups Administration pass, 15 tests in all.

The assertions at the end of that test have to be swapped on `test/admin-portlet-specs`.

## Open

* The store's two caches aren't replicated in a cluster. Another node can show the old groups for up
  to 300 seconds.
* Deleting a group doesn't remove its members' entries from the store's caches.

## Proposed LOG rows (MOD-I?)

| Row | Area | Issue | Proposed status |
| --- | --- | --- | --- |
| MOD-I? | Groups | After a change of a group's members, the portal showed the old groups of a member for some minutes. Portlet Administration seemed not to store a category. | Fixed on `fix/portlet-admin-categories`. Upstream has it since 5.0.0, and in a second cache since 5.15.0. |
| MOD-I? | Groups, cluster | The store's caches of parent groups aren't replicated. | Open |
