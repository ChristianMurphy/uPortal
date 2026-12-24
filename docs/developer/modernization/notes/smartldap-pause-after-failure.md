# Pause SmartLDAP after a failed first build

Branch `fix/smartldap-pause-after-failure`, on `staging/landing-40` (b98a572dc8). It follows
`fix/keep-layout-while-source-fails` (MOD-I685), which left SmartLDAP out of the pause.

## The fault

`SmartLdapGroupStore` builds a tree of the groups from the directory on the first use, and again every
`groupsTreeRefreshIntervalSeconds`. When the first build fails, for a directory that does not answer or a
wrong filter or base, `isTreeRefreshRequired` returns true whenever the tree is missing, before the interval
is looked at, so every group lookup started a fresh build and waited for it, and the refresh interval never
held the retries back. One sign-in asks for groups more than once (find, parents,
search, members), so one sign-in waited more than once, and every later sign-in waited again.

Startup is not affected: the tree is built lazily on the first use, so a directory that does not answer does
not hold up the portal's start.

The earlier `SourceFailures` fix already handles the crash and the hang. A failed build records a note, and
the lookups return empty rather than throwing a `NullPointerException`. It did not hold back the repeated
build.

## The change

* **A pause after a failed build.** After a build fails and no tree is built, `retryTreeAtNanos` is set
  `groupsTreeFailurePauseSeconds` ahead on a monotonic clock (`System.nanoTime`), the same 10 second pause
  `SourceGate` uses for sources of attributes. Within the pause the store waits rather than build. The
  request goes on without the tree, and `isTreeMissing` still adds the `SourceFailures` note, so stored
  layouts are kept. The pause
  is after any failed build, so a wrong filter or base is not retried on every request either.
* **One build at a time.** A `treeBuilding` marker, set under the lock and cleared in a `finally` so an
  `Error` cannot strand it, keeps a second build from starting while one runs, even one that takes longer
  than the pause.
* **The first build is shared.** While the first build runs, every caller that needs the tree waits for that
  same worker, so after a restart with a directory that answers they all have the groups rather than a page that
  misses them. The worker is held in a field and handed to later callers under the lock; the join is outside
  the lock, so the worker can store its result. With a directory that does not answer they share one timeout,
  and after it no caller waits again. A build after that failed first one runs in the background, and a
  request that finds the tree still missing goes on with the note.
* **Refresh disabled.** With `groupsTreeRefreshIntervalSeconds` zero or less the first tree is still built,
  and a failure is still retried after the pause. `lastTreeRefreshTime` and the background refresh of a tree
  that already exists are unchanged.

## Evidence

Measured against a black hole directory (accepts the connection, answers nothing) with a 700 ms read
timeout, each build took about 2 seconds, about three round trips.

| | Before (landing-40) | After |
| --- | --- | --- |
| Five sign-ins, directory not answering | five builds, about 10 s in all | one build, then nothing for the pause |
| One sign-in | a build for each group lookup | one build, later lookups wait for nothing |

Unit tests, with a test clock so none of this waits in real time (`SmartLdapPauseAfterFailureTest`): a
sign-in during the pause does not start a build and still adds the note; two callers during a slow first
build both get the groups; two callers during a failing first build both get the note from one build and
nobody waits again; the groups are there after the pause once the directory answers, without a restart; with
the refresh disabled the first tree still builds and a failure is retried after the pause.

## Limits

* The first build still waits for one build and its timeout, and the callers that arrive while it runs share
  that one wait. The default contexts set a 5 second read timeout, so that is a few seconds; a `ContextSource`
  of a site's own with no read timeout would wait without end.
* Each server of a cluster finds out by itself, and its first sign-in waits.
* The pause is SmartLDAP's own. Grouper does not have it.
