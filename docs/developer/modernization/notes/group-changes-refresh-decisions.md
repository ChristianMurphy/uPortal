<!-- markdownlint-disable -->

# Group changes refresh the cached permission answers

Branch `fix/group-changes-refresh-decisions` in uPortal, on top of `fix/decision-marker-stamps`
(`decision-marker-stamps.md`).

## Cause

A permission answer depends on the groups of the person, and for a portlet on its categories. The
caches of groups are emptied when the members of a group change. The cached answers weren't, so they
followed a change of members when they expired: after up to 180 s in `PRINCIPAL_HAS_PERMISSION` and
up to 300 s in `HAS_UNBLOCKED_GRANT`, which the first one is computed from. The groups of a target
have a cache of their own, `ENTITY_PARENTS_CACHE` (180 s).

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
  the marker, and Ehcache's replicator keeps that order. An answer that a node computes in between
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
each changed group, as after a permission change.

## Evidence

* `GroupChangesRefreshDecisionsTest` has two nodes with the real group store, group service and
  `AuthorizationImpl` on one HSQLDB. Its 12 cases cover a member added and removed, a group in a
  group, a deleted group and a changed category, each at the next request, and the removals on the
  second node. A change without a transaction sends one event, and so does one within a caller's transaction. A
  change of three members sends one too. A change that is rolled back sends none. In one case another check runs between
  the commit and the event, and its answer isn't used afterwards.
* The next request of a signed-in user in a running portal, while another JVM of the same JGroups
  cluster imports: 200 after the user was added to a group with the permission, and 403 after the user
  was taken out.

Seeded faults, each in a copy of the code:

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
  `GroupMemberImpl.parentGroups` (300 s each), then the permission answers. The event alone would
  compute the answers again from these same caches. They would have to be emptied first, after the
  outermost commit and on every node. The caches of the PAGS store are local today. They
  also need a replicator, and the PAGS store needs a guard against late puts like
  `ParentGroupsCacheGuard`. That is a change of its own.
* `ParentGroupsCacheGuard` works within a node. A node that read a group's members just before another
  node changed them can cache them just after the removal arrived. They stay until they expire
  (`parentGroups`: 300 s).

## Proposed LOG rows

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| (new) | Security | A change of a group's members, or a deleted group, reached the cached permission answers only when they expired | **Fixed** (`fix/group-changes-refresh-decisions`). The group service sends one event for each change, after the commit and the evictions, and the permission answers are refreshed on every node. |
| (new) | Groups | A changed PAGS definition reaches memberships when `pagsGroup`, `membership` and `parentGroups` expired one after the other (300 s each), and the permission answers after that | Open. Empty the three caches of the PAGS store and `parentGroups` after the commit, on every node, then publish `GroupMembersChangedEvent`. |
