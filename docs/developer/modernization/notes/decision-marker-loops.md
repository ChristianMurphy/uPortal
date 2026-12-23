<!-- markdownlint-disable -->

# Old answers stored while a node empties a decision cache (MOD-I405)

Branch `fix/decision-marker-loops` in uPortal, from the integration branch at `29f02cbd4a`. Step S5
of `p4-3-plan.md`.

## Cause

`permission-race.md` has the design of the marker. It goes from `HAS_UNBLOCKED_GRANT` before each
step of a permission change, and a check stores its answer only while the marker it read at its
start is still there. A "remove all" takes the entries out one key after the other, though, and some
answers are computed from another entry of the same cache:

* A member's answer in `HAS_UNBLOCKED_GRANT` comes from its group's answer there. A check that
  starts after the marker went, reads the group's old answer before the loop gets to it, and stores
  the member's answer after the loop passed the member's key, kept the old answer for 300 s.
* An activity the database doesn't define is answered with the cached administrator decision from
  `PRINCIPAL_HAS_PERMISSION`. The same order kept that answer for 180 s.

## Fix

`AuthorizationImpl.clearPermissionDecisions` clears each cache twice, and removes the marker before
each clear: first both rounds for `HAS_UNBLOCKED_GRANT`, then both for `PRINCIPAL_HAS_PERMISSION`.
The second clear takes out an answer that was stored during the first. The marker's removal before
it stops a check that read an old entry during the first clear and hasn't stored its answer yet.

The other nodes get the removals in the order they were made, which gives them the same
protection. Only
`Cache.evict` and `Cache.clear` of Spring are used, so the change of the cache provider doesn't
affect it.

**Why not let the fallback call the policy directly.** That closes only the second case. The first
one is inside the policy's own cache, and would need a second clear anyway. It would also compute
the administrator decision again for each undefined activity.

**Cost.** Each change sends two more removals of the marker and two more "remove all" events. The
second clear finds at most what was stored during the first. An answer that a check stores
between the two clears is computed once more.

## Evidence

`PermissionDecisionCacheRaceTest` has six new tests, each for a grant and for a revocation. They
stop the loop of one node and run a check there, on the node that makes the change and on the node
that receives it. In two of the tests the check stores its answer only after the whole change.

| Code | Runs that fail, of 22 |
| --- | --- |
| Before the fix | 12, all of the new ones. "the member's next check on node A expected true but was false", and the like |
| Fix without the second removal of the marker (seeded) | 4, where the check stores its answer after the change |
| Fix without the second clear (seeded) | 8, where it stores its answer during the loop |
| Fix | 0 |

The tests of uPortal-security-permissions (with the marker over a real JGroups channel), the
migration freeze test and SpotBugs of that module also pass.

The new tests cover a member and its direct group, and the undefined activity.

## Proposed rows

* MOD-I405 is **fixed** by clearing each decision cache twice with the marker removed before each
  clear (`notes/decision-marker-loops.md`). Two in-loop cases on two nodes in
  `PermissionDecisionCacheRaceTest` fail without it.
