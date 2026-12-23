<!-- markdownlint-disable -->

# Cached permission answers have the marker they were computed under (MOD-I405)

Branch `fix/decision-marker-stamps` in uPortal. It replaces `fix/decision-marker-loops`, which
removed the marker and emptied each cache twice. That closed the two cases of MOD-I405 and left
others open, so it isn't meant to land.

## Cause

`permission-race.md` describes the first version of `DecisionCacheMarker`. A check compared the
marker when it stored its answer. It didn't look at the marker when it read an answer. An old answer
that was in a cache for a moment could be read by a second check, which stored its own answer from it
under the new marker. These orders of events did that, on the node that made the
change and on the others:

* A node empties one of the decision caches key by key, and a check reads an old answer that the
  loop removes later. The cases in the row of MOD-I405 are of this kind.
* A group's answer is computed from its own group's answer, and a member's answer from the group's.
  With three levels, a second loop doesn't help: the old answer moves down one level in each loop.
* A check stores its answer, sees that the marker is gone and takes the answer out again. Another
  check can read the answer between these two steps. Permission sets were stored in the same way.
* `MergeViewCacheClearer` empties all caches one after the other after a network split, in no fixed
  order. A cache that is emptied early can be filled again from one that is emptied later.

## The rule

An answer is used only under the marker that was in the cache before anything it depends on was
read.

* A check reads the marker, then the cached answer. An answer with another marker counts as a miss.
* On a miss the check computes the answer and caches it with the marker it read at the start.
* A change stores the permissions, then removes the marker. The next check puts a new random one.

A check that uses cached answers read the marker before them, and found that same marker on each. Its
own answer gets that marker too. When a change removes the marker, an answer goes out of use together
with everything that was computed from it. An old answer can be stored at any time after the change
and nothing uses it. The order in which the caches are emptied no longer matters, and neither does
the order in which another node receives the removals. The rule covers
`PRINCIPAL_HAS_PERMISSION`, `HAS_UNBLOCKED_GRANT` and `IPermissionSet`.

`AuthorizationImpl` still empties the two decision caches after it removed the marker. That only
frees memory. It no longer removes the changed principals' permission sets, because they are out of
use too.

## Writes that don't go through AuthorizationImpl

The permission imports and the removal of a user write to `UP_PERMISSION` with their own SQL. The
cached answers are refreshed after them too, through one method,
`IAuthorizationService.forgetPermissionDecisions()`. `AuthorizationImpl` uses the same method for its
own changes.

* The marker has to go after the outermost commit. Before it, a check on another connection reads
  the old rows and caches them under the new marker. `forgetPermissionDecisions()` removes the marker
  at once. If a transaction is active it also registers a synchronization, which removes the marker
  again after completion: after a commit, a rollback or an unknown outcome.
* `RDBMUserIdentityStore.removePortalUID(String)` calls it in its transaction. `removePortalUID(int)`
  runs that method in a transaction of its own, and the second removal comes after the outer commit.
* `PermissionImporter` runs the script of a permission import and calls the method after it. The v3-1
  and v5-0 permission sets use it, and so does the older single `permission` format (v2-6), whose
  script writes to the same table.
* The importers take the authorization service directly, so Spring creates it while
  `portalDataHandlerService` still collects the importers and exporters.
  `PortalDataTypeTargetProviderImpl` used to read the types of data from it once, when it was created,
  and got an empty list. `/api/import` and the exports then answered 401, also for an administrator.
  It now asks for the types each time. There are 14, so a walk through the list costs next to nothing.
  An importer of a site may take the service directly too, which had the same effect before this
  branch. For a while a factory (`authorizationServiceFactory`) kept the old order of the beans. It
  isn't needed any more.
* An import of many files does this once per file. Each file is a transaction of its own, and files
  run in a thread pool. One removal at the end would need a new hook in
  `JaxbPortalDataHandlerService`, which treats all data types alike.
* The method is a `default` one that does nothing, for a site with its own
  `IAuthorizationService`.

## Choices

* **A cache of its own for the marker.** In `HAS_UNBLOCKED_GRANT` the marker expired after 300 s.
  That was harmless while it only guarded the put. Now its end puts every answer out of use, also
  the permission sets, which live for 6 hours. Up to 1000 permission sets would be read from the
  database again every 5 minutes. Renewing the marker with a put isn't safe, because the put can
  bring back a marker that a change just removed, and Ehcache refuses a compare-and-set on a
  replicated cache (MOD-I404). The new cache is `eternal`. A site with its own `ehcache.xml` has to
  add it, and the portal says so when it starts. The other way, a silent default without
  replication, would leave the other nodes with old permissions.
* **A marker that is lost** (the cache was emptied, or a node restarted) costs a round of misses. It
  can't make an old answer valid again, because each marker is a new random value.
* **A removal from another node** arrives as before. The removal is sent even if the sender has no
  marker itself.
* **A change that fails.** The marker is removed in a `finally`, because the store may have written
  something before it failed. Before, an exception in the store or while the permission sets were
  removed skipped the clears.
* **`IPermissionSet` no longer replicates updates.** A node now replaces an old set in place. The
  replicator sent such an update as a removal, and it would have removed the other nodes' new sets.

## Cost

A hit reads the marker and the entry. Measured with Ehcache 2.6.11 on JDK 21, 131072 decisions in
the cache and a permission set of 20000 permissions. The machine was busy with other builds
(load 13 on 4 cores), so only the comparison says something:

| Hit | One thread | Four threads |
| --- | --- | --- |
| Decision | 1.4 to 1.7 µs before, 2.2 µs now | 5.7 to 6.2 µs before, 8.4 to 9.3 µs now |
| Permission set | 0.3 to 0.4 µs before, 0.7 µs now | 2.6 to 3.2 µs before, 4.7 to 5.2 µs now |

The size of a permission set doesn't matter for a hit. A miss reads the marker once in each layer,
where it read it three times.

After any permission change each node reads all permission sets again as they are needed, at most
1000. Before, only the sets of the changed principals went. The decision caches were emptied
completely before, too.

## Evidence

* `PermissionDecisionCacheRaceTest` runs 38 times (19 cases, grant and revocation) on two nodes
  built from `ehcache.xml`. All pass. Compiled against the code of `feat/uportal-6`, without the
  parts that need the new cache, 26 of 36 runs fail. 12 of them are the runs written for the first two
  cases of MOD-I405. The other 14 cover three levels, late answers and permission sets, and the caches
  emptied in every order. Against `fix/decision-marker-loops` those 14 fail.
* The tests no longer expect that a check during a loop sees the old answer. With the stamps it sees
  the new one.
* `DecisionCacheMarkerChannelTest` checks the rule over the JGroups invalidation channel of P4-3,
  with a sender that has no marker.
* `AuthorizationImplCacheTest` checks that the marker's removal alone is enough, and that a change
  that fails in the store removes it.

* `PermissionWritesOutsideTheServiceTest` checks again after a write whose old answers were cached,
  both the decision and the permission set. It runs the real scripts and SQL on HSQLDB. In each write another connection checks just
  before the outermost commit. All 10 tests pass. Without the calls all 10 fail.
  Without the removal after completion 6 of them fail. Those cover both forms of `removePortalUID`, a
  caller's own transaction and a rollback.

* The order of the beans, from the log of Spring's bean factory while `ImportPermissionTargetsTest`
  starts the root context (971 beans). The reference of the importers makes Spring create 25 beans
  earlier than before this branch. One of the beans that they ask for isn't initialized yet at that
  time: `portalDataHandlerService`, asked by `PortalDataTypeTargetProviderImpl`. No other bean gets one
  that isn't ready and that it got ready before.
* `ImportPermissionTargetsTest` also has an importer of a site that takes the authorization service
  directly, and checks that an administrator may import and export every type.

Seeded faults, each in a copy of the code:

| Fault | `PermissionDecisionCacheRaceTest` (38) | `AuthorizationImplCacheTest` (10) |
| --- | --- | --- |
| None | pass | pass |
| The marker of a decision or a policy answer isn't compared | 26 fail | not run |
| The marker of a permission set isn't compared | 36 fail | not run |
| A decision is stored with the marker that is there at the end of the check | 4 fail | not run |
| The marker expires after 300 s | 2 fail | not run |
| The marker isn't removed when `delete` fails | pass | 1 fails |

## What is left

* The Caffeine branch (`feat/cache-provider-caffeine`) has to add the region
  `org.apereo.portal.security.provider.DecisionCacheMarker` with removals sent and no time to live.
  `IPermissionSet` needs removals only. Its comments on the marker in `HAS_UNBLOCKED_GRANT` go.
* This branch doesn't change the marketplace list per user. It depends on permissions and expires after
  300 s.
* A bulk import of permissions removes the marker for each file. The permission sets are read from the
  database again as they are needed, and also between two files.
* Group changes, and the target categories in `AuthorizationImpl.ENTITY_PARENTS_CACHE`, are covered by
  `fix/group-changes-refresh-decisions` (`group-changes-refresh-decisions.md`).

## Proposed LOG rows

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-I405 | Security | (as it is) | **Fixed** (`fix/decision-marker-stamps`). Every cached decision, policy answer and permission set has the marker it was computed under. It is used only while that marker is in the marker's cache. A permission change removes the marker on every node. The marker has a cache of its own without a time to live, which a site's own `ehcache.xml` has to add. `PermissionDecisionCacheRaceTest` fails in 26 of 36 runs on the code before. |
