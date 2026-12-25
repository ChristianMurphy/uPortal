# Pause Grouper after it stops answering

Branch `fix/grouper-pause-after-failure`, on `test/landing-43-trial`. It is the Grouper counterpart of
the SmartLDAP pause (`SmartLdapGroupStore`, `smartldap-pause-after-failure.md`), which left Grouper out.
Grouper reuses the circuit breaker the attribute sources already have, `SourceGate`, moved for this change
from uPortal-persondir to uPortal-utils-core, beside `SourceFailures`.

## The fault

`GrouperEntityGroupStore` makes a web services call for each read: `find`, `findParentGroups` (the call
that decides a user's tabs at sign-in), `searchForGroups`, `findEntitiesForGroup`, `findMemberGroups` and
`contains`. At sign-in the portal walks a user's groups and asks Grouper for the parent groups once per group
in the walk, so a user in several groups makes several calls one after another. When Grouper stops answering
each of those calls waits its whole socket timeout (`grouperClient.webService.httpSocketTimeoutMillis`,
90000 by default), and the first page waits about that timeout times the number of calls, which runs to
minutes at the default value. A second sign-in waits all over again, because nothing about the outage is
remembered.

MOD-I685 (landing 40) already keeps a failed read from throwing: the read notes the `SourceFailures`
"Grouper" source and answers empty, so a user's saved layout is kept through an outage rather than rewritten
as though the user had lost those groups. It did not hold back the repeated calls.

Startup is not affected: the calls are made lazily at sign-in, so a Grouper that does not answer does not
hold up the portal's own start.

## The change

* **One `SourceGate` for the store.** Each read asks through a `SourceGate`. After a call cannot connect to
  Grouper or does not answer in time, `SourceGate` leaves Grouper out for `failurePauseSeconds`. During the
  pause a read skips the call, answers as a failed read does today (no groups, `null`) and still notes the
  `SourceFailures` "Grouper" source, so stored layouts are kept. After the pause one call tries Grouper while
  the others go on without it. The default is 30 seconds. Set `uportal.grouper.failurePauseSeconds` in
  `grouper.client.properties` to change it, read the way `uportal.stem` is read from that file. Zero or less
  turns the pause off. The pause does not grow. One call every 30 seconds reaches a Grouper that is still
  down, and a longer pause would only keep people without their groups for longer once Grouper is back.
* **The store's own test for an outage.** grouperClient judges a call by its `X-Grouper` headers, not by an
  exception type. A 502, 503 or 504, or an HTML page, from a proxy in front of a Grouper that is down comes
  back as a `GcWebServiceError` without a Grouper result, which the socket test built into `SourceGate` would
  not recognize. The store passes `SourceGate` its own test instead. Grouper answered only when the error
  holds a real Grouper result (a `WsResponseBean` with result metadata). A refused connection, a read timeout
  and a 500, 502, 503 or 504 without a Grouper result all count as a failure to connect. An answer about one
  group or subject that is not there is Grouper answering, and leaves nobody out.
* **The guards in `SourceGate` carry over.** A question is closed in every case, so an `Error` from the one
  call after the pause cannot leave the pause stuck on. The source is not left out when another call answered
  since the failing one began, so one slow search does not take Grouper away from everybody, and a call that
  hung through an outage and fails after Grouper is back does not start a new pause.
* **Writes are not skipped.** `update`, `updateMembers` and `delete` are left alone. `contains` keeps its own
  behavior of no catch, as before.

## The timeouts

grouperClient 2.6.19, on its shaded Commons HttpClient 3.1, uses `httpSocketTimeoutMillis` as the socket read
timeout (`setSoTimeout`, 90000 by default) and `httpConnectionManagerTimeoutMillis` as the wait to borrow a
pooled connection (`setConnectionManagerTimeout`, 90000 by default). It does not set a TCP connect timeout,
so the three outages differ:

* A host that accepts the connection and then does not answer is bounded by `httpSocketTimeoutMillis`. The
  replay server in the evidence below behaves this way.
* A host that turns the connection down with a reset fails at once.
* A host that swallows the connection attempt, a true black hole or a machine that is down or a firewall, is
  bounded by the operating system's connect timeout, which is minutes on Linux, and no portal setting lowers
  it. Lowering `httpSocketTimeoutMillis` does nothing for this one. The pause still bounds the repeated cost.

## Evidence

A deployed portal signs in a user who is in several groups, against a replay server that accepts the
connection and then does not answer. Each call ends at the socket timeout. "Before" is the pause off. The
figures are the seconds a first page took, and a second sign-in right after it.

| socket timeout | first page, pause off | first page, pause on | second sign-in, pause on |
| --- | --- | --- | --- |
| 5 s  | 154 | 10 | 1 |
| 10 s | over 550 | 14 | 1 |
| 90 s | over 550 | 93 | 1 |

"Over 550" means the first page was still making one call after another when the measurement's per-request
cap of 550 seconds cut it off. At 5 seconds the page ran to the end and made about thirty calls. The grouper
service's own answer cache is off in this run, as the test harness sets it, so every group check on the page
makes its own call. A page makes fewer calls with that cache on, but each call still waits the whole socket
timeout and the portal remembers nothing about the outage between sign-ins. The pause bounds the repeated
cost either way. With the pause on, the first page costs about one socket timeout and a second sign-in that
follows at once costs about a second.

## 5.17

At 657741e9b every read in the store but `contains` already catches the exception, logs a WARN and answers
empty or null. It does not throw. What 5.17 lacks is any mark on that empty answer, so a sign-in during an
outage goes on as though the user's groups were gone, and the per-group calls wait one after another with no
pause between them. The `SourceFailures` note (landing 40) and this pause are both additions on that
baseline.

## Limits

* The first call after the pause still waits its one timeout, and a host that swallows the connection attempt
  waits the operating system's connect timeout, which no portal setting lowers.
* Each server of a cluster keeps a `SourceGate` of its own, and its first sign-in during an outage waits.
* SmartLDAP's own pause stays as it is: it guards one background build of a tree, not single calls.
