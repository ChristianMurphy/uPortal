# Leave out a source of attributes that can't be reached

Branch `fix/skip-unreachable-source`, on a merge of `fix/ldap-timeouts` (3cd4bdb77e) and
`fix/keep-layout-while-source-fails` (2718c150db). It belongs to MOD-I685.

## The fault

With the timeouts, a request gives up on a silent directory after some seconds. But every request asked it
again, and the portlets of a page each asked for the same user. With 200 users the requests used up the web
threads and the 100 database connections. Then pages failed that need nothing from the directory.

## The change

* **One question for each person at a time.** In `CachingPersonAttributeDao`, one caller reads, and the
  others with the same question wait for its answer or its failure, at most 10 seconds. After that they read
  by themselves. Only those who waited for a failure get it. If a source looks up the same person on the
  reading thread, that thread doesn't wait for itself. After `removeUserAttributes`, nobody new gets an
  answer from before it.
* **A pause for a source that can't be reached.** `SourceGate` leaves it out for everybody for 10 seconds.
  Then one caller asks, and the others go on without it until that one has an answer. A request without the
  source gets the same result and the same note in `SourceFailures` as after a failure, so the stored
  layouts are safe in the same way.
* **What counts.** Only a timeout, a refused connection and the like, for a question about one person. A
  silent directory, a refused and a closed connection are all a `javax.naming.CommunicationException`, on
  JDK 21 and 25. With an anonymous login Java doesn't send anything before the pool's test of the new connection, so a
  silent directory shows up as the pool's `NoSuchElementException` "Unable to validate object", which counts
  too. Any other error is an answer. A full connection pool says nothing either way. If the source
  answered somebody else meanwhile, a timeout doesn't count, because then only that query was slow.
* **The LDAP pool.** With `maxTotalPerKey`, commons-pool 2.13.1 ignores the wait limit of 1 second as long
  as another caller is opening a connection. With `maxTotal` it keeps to it, so `pool.maxActive` sets that
  now.
* **Idle connections.** The pool tests them one after the other before it opens a new one, and each test
  waited for the read timeout. `SilentDirectoryValidator` waits for one of them. After that it gives up the
  others without a test for 10 seconds. A new connection is always tested.

## Evidence

A 6.0 portal on HSQLDB, 4 cores, 2 GB heap, LDAP behind a proxy that can go silent or refuse connections.
200 users open a page about every 8 seconds. The caches of attributes and parent groups were cut from 900
and 300 seconds to 90, so that every user needs the directory during the outage.

| | Pages | p50 | p95 | Longest | Over 2 s | Errors |
| --- | --- | --- | --- | --- | --- | --- |
| Healthy | 1450 | 0.22 s | 0.28 s | 0.6 s | 0% | 0 |
| Silent for 170 s, before | 3007 | 0.30 s | 16.3 s | 55 s | 36% | 301 |
| Silent, without the pause | 3924 | 0.22 s | 3.0 s | 8.0 s | 15.2% | 0 |
| Silent, now | 4110 | 0.22 s | 0.26 s | 8.1 s | 1.3% | 0 |
| Refusing, now | 4133 | 0.22 s | 0.27 s | 1.7 s | 0% | 0 |

The slow pages are those of the one request that asks, and of its user's other portlets.

* With users one after the other, the first sign-in after the directory stopped answering took 24.1 seconds with
  four idle connections: 5 seconds for each, and 3 for the bind on a new one. Now it takes 9.1 seconds. The
  8.1 seconds in the load test fit one idle connection. Later sign-ins, each after the
  pause, took about 4 seconds.
* With an anonymous login, each sign-in took 11.1 seconds, because the pause never began and the next question
  of the sign-in waited again. Now the first takes 10.9 seconds, and later ones, each after the pause, 5.8.
* When only the idle connections were dead, as after a firewall dropped them, a sign-in took 5.8 seconds and
  had all attributes, and the next one took 0.7 seconds.
* The log has one line when the source is left out and one when it answers again.
* A person with two entries in the directory signed in again and again while 60 others did. All had their
  attributes within 1.2 seconds.
* A new person's first sign-in during the outage stored the same rows as another's while the directory answered.
  That person gets the page without the fragment for the group from LDAP, and an open page has it about a
  minute after the directory is back. A tab that they added meanwhile stays.
* A JGroups cluster of two servers ran with 60 users on each, and a directory that can go silent for each
  server separately. When it was silent for both, and then for one, each server noticed by itself and had it back by
  itself. The other server kept all attributes. There were no errors.
* Groups and permitted portlets of three users were the same as with the pause turned off.

## Limits

* The first request after each pause still waits for the timeout. If the pool has an idle connection, it
  waits twice, 8 to 10 seconds. The second wait is for a new connection. It stays, because a firewall can
  drop an idle connection without a word while the directory is fine.
* A third wait is possible in a rare case. The pool opens a connection in the background if it has none idle,
  and tests that one only about 2 minutes later. Until then it counts as new, also beside other idle ones.
* If only one person's question is slow, and nobody else asks the source in that time, it is left out for 10
  seconds.
* The pause is for sources of attributes. SmartLDAP and Grouper don't have it.
* Each server of a cluster finds out by itself, and its first request waits for the timeout.
* A request keeps its database connection while its portlets wait for the source.
  `OpenEntityManagerInViewFilter` holds the `EntityManager`, and Spring's `HibernateJpaVendorAdapter` tells
  Hibernate to keep the connection from the first query to the end, which stays as it was.

## Proposed LOG rows

| ID | Area | Finding | State |
| --- | --- | --- | --- |
| MOD-I? | Attributes | With a silent directory, requests used up the web threads and database connections, and pages failed for everybody. | **Fixed** |
| MOD-I? | LDAP | `pool.maxWait` wasn't kept while other callers were opening connections. | **Fixed** |
| MOD-I? | Database | A request keeps its database connection while it waits for its portlets. | Open |
