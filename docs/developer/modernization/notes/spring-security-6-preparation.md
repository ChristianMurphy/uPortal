<!-- markdownlint-disable -->

# Spring Security 5.8 with the defaults of 6.0 (P4-4 to P4-7)

Branch `refactor/spring-security-6-preparation` in uPortal and in uPortal-start, from the
integration branch at `29f02cbd4a` (uPortal) and `835cb4cac` (uPortal-start).

The list of settings comes from the guide "Preparing for 6.0" of Spring Security 5.8, read from the
`spring-security` repository at the tag of 5.8.16, and from the sources of the 5.8.16 jars.

## What is switched on

One commit each, in this order.

1. **Session strategy.** `authentication-strategy-explicit-invocation="true"`. A filter that adds a
   user does that work itself. `PortalPreAuthenticatedProcessingFilter` starts a new session at
   `/Login`, and gives a session a new id for a bearer token, as `SessionManagementFilter` did
   (MOD-I518). In both places it also checks that the session doesn't have the id that the request
   came with. Tomcat uses that id again for a new session when another web application has a session
   with it and the cookie is for all applications. A bearer token for the first user of a session
   also replaces the session's CSRF token, as before. This commit is first: with an explicit save,
   `SessionManagementFilter` finds the context already saved and would stop changing the id
   without a word.
2. **Explicit save.** `security-context-explicit-save="true"`, with
   `DelegatingSecurityContextRepository` over the request attribute and the session, which is the
   default of 6. `SecurityContextHolderFilter` takes the place of
   `SecurityContextPersistenceFilter` and loads the context only when something reads it. The
   filter saves the context after a return from a swapped identity (`/Login`), and an empty one at
   `/Logout`.
3. **Deferred CSRF token.** A token is read from the session, or made, when something needs it.
   Portlets render in threads of their own and share the request. Without a lock, the first page
   of a session could make one token per portlet and keep one of them.
   `SharedCsrfTokenRequestHandler` loads it once.
4. **Page cache.** The CSRF token was in the key of the theme cache. The theme now writes a
   placeholder, and a step after the cache puts the token in. Needed for the next commit only.
   The placeholder is random and changes with each start, so only the theme can write it. The cache
   holds an event in its place and not the text. A cached page works on every node and after a
   restart.
5. **BREACH protection.** `XorCsrfTokenRequestAttributeHandler`.
6. **Request cache.** `matchingRequestParameterName` is `continue`.
7. **AuthorizationFilter** for all dispatcher types, in place of `FilterSecurityInterceptor`.
   `permitAll` for every URL, because `AuthorizationFilter` refuses a URL without a rule to a
   guest.
8. **`request-matcher="mvc"`.** The portal's one pattern becomes the same matcher either way.
9. **Method security.** `method-security` in the two servlets with annotated controllers. The
   root context's `global-method-security` turned on no annotation, so it is gone.

10. **`X-XSS-Protection`** is set to `1; mode=block`, the value of today. Spring Security 6 would
    change it to `0` without a word (found by the trial on `chore/jakarta-trial`).

Tests that build a `CsrfFilter` of their own (ten classes) set `CsrfTokenRequestAttributeHandler`. They
send the token as the session has it, and version 6 refuses that by default.

## Readers of the CSRF token

| Reader | How it gets the token | Result |
| --- | --- | --- |
| Portlet action and resource URLs (`UrlSyntaxProviderImpl`) | request attribute | works, each page has other URLs |
| Page meta tags (`respondr.xsl`) | placeholder, replaced after the theme cache | works, and the page still comes from the cache |
| `up.csrfHeaders()` and its callers (favorites, layout, uploads, entity selector, permissions, analytics) | meta tags | works |
| Web components (`WebComponentChannelRenderer`, `api-client.ts`) | element attribute | works, also from cached channel content, because an older text is still valid |
| Form tags in portlets and JSPs (`CsrfRequestDataValueProcessor`) | request attribute | works |
| REST API | header or parameter, read by `CsrfFilter` | works, and bearer requests still don't need it |
| Soffits | they don't read it. Their action URLs come from the portal | nothing to do |
| HTTP replay (uPortal-start) | a pattern for a UUID in an action URL | adapted, and the new text is masked |

## Settings that don't apply

* **Password encoder constructors and `Encryptors.queryableText`.** uPortal doesn't call them. Password
  hashing is P5-4.
* **Remember-me with SHA-256.** No remember-me.
* **`AuthenticationFilter` and service exceptions** (`rethrowAuthenticationServiceException`). It is
  about `AuthenticationFilter` and `AuthenticationEntryPointFailureHandler`. uPortal has neither.
  Its preauthentication filter lets a failed request go on as a guest, as before.
* **`shouldFilterAllDispatcherTypes` in `web.xml`.** The filter mapping has no dispatchers, so the
  chain runs for requests only. That is a choice of the portal's: forwards inside the portal have
  passed the chain once, and every URL is permitted anyway.
* **WebSocket security, `CookieCsrfTokenRepository`, `hasIpAddress`, `hasRole` prefixes, own
  `AccessDecisionManager`, own `SecurityContextRepository`.** uPortal has none of these.
* **Java configuration** (`WebSecurityConfigurerAdapter`, `authorizeHttpRequests`,
  `securityMatcher`, `@Configuration` on `@EnableWebSecurity`, reactive). uPortal configures
  Spring Security in XML.
* **Exception handling.** The portal has no login page of Spring Security. `/Login` and
  `RequireValidSessionFilter` send guests on, before a rule could refuse them.

## Evidence

* `SecurityFilterChainTest` sends requests through the chain of `securityContext.xml`. The first 12
  tests pass. With `securityContext.xml` and the filter of `29f02cbd4a`, 6 of them fail. They
  check the session id after a sign-in, `AuthorizationFilter`, what is read from the session, and
  the form of the token. The other 6 guard what must not change.
* Three more tests of that class run the chain in an embedded Tomcat, next to a second application
  whose session has the id that the browser sends. After a sign-in with a password, with a bearer
  token or into a swapped identity, the portal's session has an id of its own. These tests, the one
  for the CSRF token of a bearer sign-in and the one for the placeholder fail on the code before
  them. `PortalSignInSessionTest` (MOD-I517) still passes.
* `CsrfTokenInCachedPageTest`, the tests of uPortal-security-core, uPortal-rendering,
  uPortal-utils-core and uPortal-api-rest, and SpotBugs pass on a local machine.
* The HTTP replay run 51235295452 of uPortal-start compared 2387 requests and 277 routes for 5 roles
  with 5.17. It found one new difference: the answer to a guest's `/health-check` has no session
  cookie any more, because no CSRF token is made for it. That is intended. The run failed on it, and the
  registry of the branch in uPortal-start has it now.
* The runs of uPortal CI, and of uPortal-start's Integration and HTTP replay workflows, are in the
  report of this topic.

## Choices

* The filter chain stays on requests only (see above). To have it on forwards and errors too, add
  the dispatchers to the mapping in `web.xml`.
* `/api` answers that hold action URLs have another ETag on each request now.

## Question for the owner

* Should `X-XSS-Protection` become `0`, as in Spring Security 6? Current browsers ignore the
  header, and their old filters could be used to break pages. The value of today is kept until you
  decide.

## Proposed rows

* MOD-I518: the id change for a bearer token now happens in
  `PortalPreAuthenticatedProcessingFilter`, tested in `SecurityFilterChainTest`.
* P4-4 to P4-7: **done** (`notes/spring-security-6-preparation.md`).
