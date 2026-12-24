<!-- markdownlint-disable -->

# Group changes refresh the cached permission answers

Branch `fix/group-changes-refresh-decisions-r2` in uPortal, with the commits of
`fix/decision-marker-stamps` (`decision-marker-stamps.md`) before it. The first version was written
for Ehcache 2. This one is on the Caffeine caches of `feat/cache-provider-caffeine-r3`.

## Settings of the caches

These lines of `cache-regions.properties` changed:

| Cache | Before | Now |
| --- | --- | --- |
| `org.apereo.portal.security.provider.DecisionCacheMarker` | not there | `size=10, cluster=removals` |
| `org.apereo.portal.security.IPermissionSet` | `cluster=invalidate` | `cluster=removals` |
| `org.apereo.portal.groups.RDBMEntityGroupStore.search` | `cluster=local` | `cluster=removals` |

`GroupMemberImpl.parentGroups` stays at `cluster=invalidate`, which sends its removals too.

## Cause

A permission answer depends on the groups of the person, and for a portlet on its categories. The
caches of groups are emptied when the members of a group change. The cached answers weren't, so they
followed a change of members when they expired. `PRINCIPAL_HAS_PERMISSION` (180 s) is computed from
`HAS_UNBLOCKED_GRANT` (300 s), so an old answer could stay for 480 s. The second cache also has an
entry for each group on the way to the permission, computed from the entry of the next one. Each such
group adds up to 300 s. The groups of a target have a cache of their own, `ENTITY_PARENTS_CACHE`
(180 s).

## Change

* `ReferenceIndividualGroupService` publishes a `GroupMembersChangedEvent` after it changed the
  members of a group or deleted a group. The group store has committed by then, and this node's
  caches of groups are evicted.
* `GroupMembersChangedListener` in `uPortal-security-permissions` calls
  `IAuthorizationService.forgetPermissionDecisions()`. That removes the marker, so the answers and
  permission sets go out of use on every node. The groups module can't call the authorization
  service itself, because it is below the security modules.
* `AuthorizationImpl` has the marker in the keys of `ENTITY_PARENTS_CACHE`. That cache isn't
  replicated, and now the groups of a target go out of use together with the answers.
* `RDBMEntityGroupStore` clears its cache of searches when a group is saved or deleted, and
  the other nodes get that removal. A search kept the key of a deleted group for 300 s.
  When a group with the same name was imported again, `EntityService` asked for the old key, got no
  group, and the REST API answered 500. The store does this itself, because a new name or a group
  without members doesn't send an event. `ParentGroupsCacheGuard` keeps out a result that a search read
  before the change.
* The import of groups writes to `UP_GROUP` with its own SQL. It now calls
  `RDBMEntityGroupStore.forgetSearches()` after the commit. Before, an import of a permission for a
  missing group cached the empty search. The permission was then refused for up to 300 s, also after
  the group was imported. `RootContextImportExportTest` imports in that order. All formats of groups go
  through the same script.

## Choices

* **One event for each change**, however many members it has. An update that changes only the name or
  description of a group sends none. The deletion of a group that is itself in local groups first
  takes it out of each of them. Each of these is a change of its own, with its own event.
* **After the commit, without a synchronization of its own.** The group store takes its own
  connection from the pool and commits on it. A transaction of the caller doesn't include the change,
  so it can't roll it back. A store that fails
  rolls back and throws before the service gets to the event.
  `forgetPermissionDecisions()` removes the marker a second time when the caller's transaction ends.
* **The order on another node.** The removals from the group caches are sent before the removal of
  the marker, and the invalidation channel keeps that order. An answer that a node computes in between
  goes out of use with the marker.
* **All answers, not only those of the changed members.** A group can contain groups, so the affected
  people aren't known without a walk through the tree. A permission change does the same.

## Cost

The refresh removes the marker and clears two caches, once for each changed group. Measured with an
import of 2000 new groups with three members each, through `dataImport` on a local HSQLDB. The same
build ran with and without the listener, in turns. The machine was busy with other builds (load 10
to 18 on 4 cores).

| Run | Without the listener | With it |
| --- | --- | --- |
| 1 | 66.7 s | 66.3 s |
| 2 | 71.3 s | 65.3 s |
| 3 | 86.5 s | 87.7 s |

There is no difference beyond the noise. In a running portal the cost is a round of fresh checks after
each changed group, as after a permission change. At about 90 group changes a second, a page took 321
ms in place of 239 ms (measured in the review).

## Evidence

* `GroupChangesRefreshDecisionsTest` has two nodes with the real group store, group service and
  `AuthorizationImpl` on one HSQLDB. Its first 12 cases cover a member added and removed, a group in a
  group, a deleted group and a changed category, each at the next request, and the removals on the
  second node. Two more cases search for a group that was deleted and saved again under the same name,
  on both nodes, and for one that is deleted while the search runs. A change without a transaction
  sends one event, and so does one within a caller's transaction. A change of three members sends one
  too, and one that is rolled back sends none. In one case another check runs between the commit and
  the event, and its answer isn't used afterwards.
* Its two nodes have the caches of `cache-regions.properties`. The messages between them are those of
  the portal's invalidation channel, without JGroups. The test delivers them one after the other. With
  `cluster=local` on the marker the changed category isn't seen on the second node, and with
  `cluster=local` on the search cache the search there returns the deleted group.
  `DecisionCacheMarkerChannelTest` covers the marker over a real JGroups stack, and
  `ClusterCacheInvalidationTest` compares each cache with `cluster-cache-modes.txt`.
* With the version for Ehcache, the next request of a signed-in user in a running portal, while another JVM of the same JGroups
  cluster imports: 200 after the user was added to a group with the permission, and 403 after the user
  was taken out.

Seeded faults, each in a copy of the version for Ehcache, run before the two cases of the search were added:

| Fault | `GroupChangesRefreshDecisionsTest` (12) |
| --- | --- |
| None | pass |
| The listener doesn't refresh the answers | 9 fail |
| `ENTITY_PARENTS_CACHE` has the target alone as its key | 2 fail |
| The event is sent before the store commits | 4 fail |
| One event for each member | 4 fail |

## What is left

* Groups that uPortal doesn't store (LDAP, SmartLdap, Grouper, file system) change elsewhere, and uPortal
  doesn't notice. Their changes apply when the caches expire, as before.
* PAGS groups can be changed in the portal, by the REST API and by an import. The definition is saved
  at once. The memberships follow when these caches expire, one after the other:
  `EntityPersonAttributesGroupStore.pagsGroup`, `EntityPersonAttributesGroupStore.membership` and
  `GroupMemberImpl.parentGroups` (300 s each), then the permission answers. That is up to 1380 s, and 300 s more for each group in
  between. The event alone would
  compute the answers again from these same caches. They would have to be emptied first, after the
  outermost commit and on every node. The caches of the PAGS store are local today. They
  also need `cluster=removals`, and the PAGS store needs a guard against late puts like
  `ParentGroupsCacheGuard`. That is a change of its own.
* `ParentGroupsCacheGuard` works within a node. A node that read a group's members just before another
  node changed them can cache them just after the removal came. These caches are filled from each other,
  and their times add up: `parentGroupEntity` (300 s), `parentGroups`
  (300 s), `HAS_UNBLOCKED_GRANT` (300 s) and `PRINCIPAL_HAS_PERMISSION` (180 s). That is up to 1080 s for
  a member of the group with the permission. A group in between adds up to 300 s more, because
  `HAS_UNBLOCKED_GRANT` has an entry for each group on the way. The same case had the same limit before
  this branch. The next permission or group change on any node ends the share of the last two caches.

## Cached queries on the other nodes (MOD-I426, MOD-I515)

Both are fixed below this branch, by two others together. The one of `user-types-without-jadira.md`
copies the table timestamps of `PortalDb` to the other nodes and makes the `.Query` regions local.
`feat/cache-provider-caffeine-r3` keeps these settings, and with it a late timestamp no longer hides a
node's own change. This branch has no part in it.

## LOG rows

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-I647 | Security | A change of a group's members, or a deleted group, reached the cached permission answers only when they expired | **Fixed** (`fix/group-changes-refresh-decisions-r2`). The group service sends one event for each change, after the commit and the evictions, and the permission answers are refreshed on every node. |
| MOD-I426, MOD-I515 | Caching | (as they are) | **Fixed** by the branch of `user-types-without-jadira.md` and `feat/cache-provider-caffeine-r3` together. |
| MOD-I648 | Groups | A changed PAGS definition reaches memberships when `pagsGroup`, `membership` and `parentGroups` expired one after the other (300 s each), and the permission answers after that | Open. Empty the three caches of the PAGS store and `parentGroups` after the commit, on every node, then publish `GroupMembersChangedEvent`. |
| MOD-I649 | Groups | A group that is deleted and imported again under the same name made a search in the REST API answer 500 for up to 300 s, because the cache of searches had the old key. Since the cache was added in 2019 (4e61dbc299, first released in 5.8.1) | **Fixed** (`fix/group-changes-refresh-decisions-r2`). The cache is cleared when a group is saved, imported or deleted, on every node. |
| MOD-I650 | API | `DELETE /api/entity/user/{name}` answers 204, but the user isn't removed. A signed-in user's session goes on. A name without a user gets the same answer. `UserImporterExporter.deleteData` only returns null. It has done so since the class was written in 2011 (c88f1854f1, first released in 4.0). The import/export portlet used `delete-user.crn` before. The other importers do not have this fault. Portlets, portlet types, stylesheets and event aggregation settings are really removed. For permission owners the call throws `UnsupportedOperationException` (since 2011, 431ca535c8). A key that doesn't exist also gets 204 for portlets, portlet types and stylesheets | Open. Remove the user with `IUserIdentityStore.removePortalUID`, and answer 404 when there is none. |
