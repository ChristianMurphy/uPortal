# Tomcat 11, as a step before Spring 7

Branches `feat/tomcat-11-servlet-6-1` in uPortal and `feat/tomcat-11-runtime` in uPortal-start, from landing
44 (`bf5f316e98` and `db7d81313`).

**Don't release uPortal 6 from this state.** Spring Framework 6.2 isn't documented for Servlet 6.1: its
[version page](https://github.com/spring-projects/spring-framework/wiki/Spring-Framework-Versions) names Jakarta
EE 10 with Servlet 6.0 as the last one it supports. The same page says that its open source support ended in
June 2026. The release has Spring 7 (ADR 0002).

## What was checked in the documentation

| Library | Servlet version in its documentation | Built against |
| --- | --- | --- |
| Spring Framework 6.2.19 | up to 6.0 | 6.0.0 |
| Spring Security 6.5.11 | none, only Java 17 | 6.0.0 |
| Spring Session 3.5.7 | 3.1 or later | 6.0.0 |

So Spring Framework and Spring Security are only seen to work on Tomcat 11, in the checks below.

## Changes

* Servlet API 6.1.0, Pages API 4.0.0 and Tomcat 11.0.30, in the build, the tests and uPortal-start. Nothing had
  to change to compile.
* The request and response wrappers of the portlet workers and of Pluto have the methods that Servlet 6.1 added:
  three forms of `sendRedirect`, and `setCharacterEncoding` with a `Charset`. Without them, the base class would
  pass them on to the portal's own response.
* `RequestParametersFilter` reads the parameters before the other filters do. A bad parameter throws since
  Servlet 6.1. Without the filter, each one wrote a stack trace to the portal's log, and `layout.json` answered
  500 in place of 400.
* uPortal-start refuses a Tomcat older than 11 for uPortal 6, also one that is already installed.

These stay as they were: `server.xml` except for a comment, `context.xml`, the portlet overlays and the list of
removed APIs. That list was made with 11.0.26, and 11.0.30 has the same API.

## Until Spring 7

The response wrappers of Spring Session, Spring Security and Spring Web override only `sendRedirect(String)`.
They save the session and write the headers before the answer is sent. A call of a newer form goes past them. uPortal
calls only the old form, and new code has to do the same until Spring 7.

## Checks

All on one machine with 4 CPUs, HSQLDB and JDK 21, unless the row says otherwise.

| Check | Tomcat 10.1.63 | Tomcat 11.0.30 |
| --- | --- | --- |
| Java unit tests | not run again | 3,829 passed |
| Browser specs | in CI: 755 passed, 17 skipped | 760 passed, 17 skipped, on a new database |
| Browser specs on JDK 25 | not run | 758 passed, 17 skipped, 1 failed (see below) |
| SQL statements of 14 requests | | the same, first and warm |
| Load test, p50 and p95 of a sign-in, two runs | 156 and 374 ms, 143 and 355 ms | 137 and 351 ms, 137 and 344 ms |
| Load test, guest page | 2 and 56 ms, 1 and 45 ms | 2 and 41 ms, 1 and 47 ms |
| Load test, one portlet | 3 and 41 ms, 2 and 27 ms | 2 and 35 ms, 2 and 30 ms |
| Published portlets that draw at full size | not counted | all 92 |

The query budget of `guest-welcome` was exceeded in both runs by the same number (11 and 9, budget 7 and 4), so
that isn't from Tomcat.

**The failed spec** is "resets the layout for every profile of the user". It fails on any database where it ran
before, with Tomcat 10.1 and landing 44 too, and the run on JDK 25 used the database of the first run. The test
user has a second profile since then. After a reset, a tab that the user adds in one profile doesn't show in the
other.

**The Configure link spec** that CI had to try again sometimes ("shows under the pointer") failed 5 of 80 times on
10.1 and 6 of 120 on 11, with 6 workers on 4 CPUs. With 2 workers, it passed 40 of 40 times on 11.

**Cluster with Redis 7.0** (local, without the images of CI). A user signed in on one server and signed out on the
other. In between, 20 pages came from both in turns. An administrator changed the title of a portlet, and the other server
showed it. It passed from both sides, before, during and after the update of the servers. The
users who were signed in at the start stayed so while the servers were updated one after the other, and when a
server went back to 10.1.

**Cookies.** The values of the portal's cookies have only letters, digits, `-` and `_`, so no quotes. A request
with the cookies of 10.1, or with quoted cookies of others beside them, keeps its session. A session id in quotes
isn't found any more, but no browser sends one.

**Largest forms.** Portlet Administration sends up to 4 fields for each group and about 20 more. The permission
editor sends 1 for each person or group, and 6 more. The limit of 10,000 is reached with about 2,500 groups on
one portlet.
