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
| `GroupMemberImpl.parentGroups` | An entity has two identifiers. The groups are stored under one and were removed under the other | 4.3.0 (`4b06f1f62`) |
| `RDBMEntityGroupStore.parentGroupEntity` and `parentGroupEntityGroup` | The store kept an entry when a group's members changed | 5.15.0 (`13476cd9b`) |

Each entry lives for 300 seconds. The first cache can take the old groups from the second one just
before they expire there, so a portlet can show its old category for up to 600 seconds. A save in
that time removes only the categories that the caches give. The portlet then has the current one
and the new one. Upstream `master` at `45f199c30` has the same code. I didn't run
it.

## Fix

* `GroupMemberImpl` removes the entry under the identifier that stored it.
* `RDBMEntityGroupStore` removes the entries of the members that `update` and `updateMembers` added
  or removed, once the change is committed.
* A delete of a group clears the store's caches after the commit. `ReferenceIndividualGroupService`
  then removes the members' entries again.
* `ParentGroupsCacheGuard` counts the changes. A reader stores the groups that it read only if no
  change came between.
* `ehcache.xml` sends removals from the store's caches to the other nodes of a cluster.

## Evidence

* The new tests in `RDBMSEntityGroupStoreTest`, each seen to fail without the fix.
* `ParentGroupsCacheTest` runs the store, the service and the save of a portlet on HSQLDB. Three
  saves in a row leave one category each time, a deleted group is gone, and a reader doesn't store
  old groups. The change happens inside the read, on the same thread, so the test doesn't depend on
  timing. Each test failed when I took out its part of the fix. Before the fix, all three failed.
* `ClusterCacheInvalidationTest` checks on two linked cache managers that a removal and a clear
  reach the other one. `cluster-cache-modes.txt` lists both caches as `remove`.
* On a local portal (HSQLDB, JDK 11, Chromium 1243) the test "doesn't store another category
  (defect)" of `entity-picker.spec.ts` passed before the fix. With the fix, the portlet has
  `Library` and no longer `Development` right after Save. The other specs of the picker, Portlet
  Administration and Groups Administration pass, 15 tests in all.

The assertions at the end of that test have to be swapped on `test/admin-portlet-specs`.

## Open

* The guard counts the changes of its own node. A reader on another node can still store groups that
  it read just before a change, for up to 600 seconds. The time for that is one query long.
* `feat/cache-provider-caffeine` at `e8c5ba5dc` deletes `ehcache.xml`. When it is merged, both
  `RDBMEntityGroupStore.parentGroup...` lines in `cache-regions.properties` need `cluster=removals`
  in place of `cluster=local`. The lines in `cluster-cache-modes.txt` stay `remove`.
* `ParentGroupsCacheGuard` uses Spring's `Cache` only, so it works with either provider.

## Proposed LOG rows (MOD-I?)

| Row | Area | Issue | Proposed status |
| --- | --- | --- | --- |
| MOD-I? | Groups | After a change of a group's members, the portal showed the old groups of a member for some minutes. Portlet Administration seemed not to store a category. | Fixed on `fix/portlet-admin-categories`. Upstream has it since 4.3.0, and in a second cache since 5.15.0. |
| MOD-I? | Groups, cluster | The store's caches of parent groups didn't send removals to the other nodes. | Fixed on the same branch. A read on another node during a change can still store old groups. |
