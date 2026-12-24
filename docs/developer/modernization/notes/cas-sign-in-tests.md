# Tests of the sign-in through CAS

Branch `test/cas-sign-in` in uPortal (from `15839562c1`) and in uPortal-start (from `d269c49067`). Only
tests, the settings of the development CAS, and one sentence in uPortal-start's docs change.

## What is protected now

| Workflow | Test |
| --- | --- |
| A user signs in, adds a portlet, reloads, opens a second page, signs out and finds the portlet after the next sign-in. Each sign-in has a new session id | `tests/ux/auth/cas-sign-in.spec.ts` in uPortal-start |
| A user the portal has never seen signs in from four browsers at once | the same spec, and `RDBMUserIdentityStoreNewUserTest` with eight sign-ins of each of ten users |
| A guest's deep link leads through CAS to the portlet, with accents, `&`, `+` and `%` in its parameters, also after the portal session has expired | the same spec |
| Somebody signed in at CAS doesn't see the form again | the same spec |
| A ticket that was used, made up or issued for another service is refused with 403. Nobody is signed in, and somebody who was signed in stays so | the same spec |
| The user is the one that CAS names. Attributes, the encrypted password, proxy tickets, and a context that was stored with its session | `CasAssertionSecurityContextTest` in uPortal |

## Evidence

* The spec passes on uPortal 5.17.9 with uPortal-start's `master`, against the same CAS 8, without the
  CSRF header that 5.17 doesn't know. `CasAssertionSecurityContextTest` passes on `657741e9b` with the old
  package names, and `RDBMUserIdentityStoreNewUserTest` with an Ehcache for the locks.
* On this branch all of `tests/ux/auth` and the proxy ticket spec pass with `authMode=cas` on HSQLDB, JDK
  21 and Chromium 1243, except for the first run (see "A blank page").
* Seeded faults in a running portal, each reverted:

| Fault | Caught by |
| --- | --- |
| the deep link loses its parameters | the deep link test |
| the session keeps its id at the sign-in | the daily test and the deep link test |
| the sign-out keeps the session | the daily test |
| an added portlet isn't stored | the daily test |
| no lock for a new user | not by the browser test. `RDBMUserIdentityStoreNewUserTest` fails, in two runs of two |

* I seeded eight faults in `CasAssertionSecurityContext`. Each one fails a test of
  `CasAssertionSecurityContextTest`.
* Added time: about 5 seconds of tests in uPortal's build, and about 30 seconds in the job
  `Playwright: hsqldb, CAS`.

## Found on the way

All of it is the same in 5.17.9, and none of it is fixed here.

* **A blank page.** Without a session cookie, `/Login` stores the wanted address in a new session and sends
  the browser to `/api/cookiecheck`. If another request of the browser gets a session in between, the check
  reads that one. It then redirects to nothing (302 without a `Location`), or to the address of the other
  tab. A browser that reopens several portal tabs can do this. The spec leaves the page before it drops
  the session cookie, so that it doesn't depend on this.
* **No password from CAS for the first user.** With `decryptCredentialToPassword`, the first
  `CasAssertionSecurityContext` after a start reads its key before it knows the algorithm. The user who signs in
  first has no password attribute, and the log says `Cannot load key from file`.
* **The development CAS asked for the password at every sign-in.** Its cookie was `SameSite=None` without
  `Secure`. This branch sets `cas.tgc.same-site-policy=lax`.

## Proposal: a page for a refused ticket

For a refused ticket, both versions show Tomcat's `HTTP Status 403 – Forbidden`. Students get there with
the back button, with a bookmark of the address, or after a long wait at CAS. A page of the portal could say
that the sign-in has expired and give a link to sign in again. The answer should stay a 403, and nobody
should be signed in. Nothing is built.

## Not covered

* Single sign-out. Neither version has it.
* An expired ticket. The portal gets the same answer from CAS as for a made-up one. By hand it was 403.
* Attributes from CAS and from a directory together, CAS or the directory away, sessions in Redis, and
  many users at once. They are next.
