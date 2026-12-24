# Error answers of the REST API

The REST API answered 500 to some requests that it can't use. A controller let the exception through, or
didn't check for null. They now answer 4xx. `UPGRADING-6.0.md` has the table.

* `RestExceptionAdvice` answers 403 to an `AuthorizationException` or a `RuntimeAuthorizationException`,
  and 400 to a `MultipartException` or an `InvalidInputException`. The last one is new. A helper throws it
  where the caller's input can't be used. Don't let the advice answer 400 to every
  `IllegalArgumentException`: that would hide the portal's own faults.
* `getEntityForPrincipal` returns null for a text that isn't the principal of an entity.
* The lookups by `fname` return null for a name that can't exist. The column's converter still refuses
  to store it.
* `PortalPermissionEvaluator` refuses `VIEW` for an entity that doesn't exist. Its answer is the same as for
  an entity that the user may not see.
* The addresses for the ratings of a portlet answer 404 for a portlet that doesn't exist or that the
  user may not see. For the second, they used to answer 200, and `POST` stored the rating. A user may
  rate a portlet that they may use, also when they may not browse to it. Whoever manages a portlet sees its
  ratings too. A rating that isn't a number answers 400.
* A guest may not rate a portlet (owner, 2026-12-24). `POST` answers 401, and `getRating` has no rating for a
  guest. A portlet that the guest may not see still answers 404, so the answer doesn't show that it exists.
  `IPerson.isGuest()` decides, because a site can have more than one guest user name. The Marketplace portlet
  has the same rule, and shows a guest a line to sign in where the form was. An administrator who acts as the
  user `guest` isn't a guest for `isGuest()`, because that session is signed in, and can store a rating
  under that name.

## `/api/preferences` (MOD-I326)

These addresses have answered 500 since they were added, because Spring never injects what the controller
needs. Nothing in uPortal calls them, and they never worked, so they and the section in API.md are removed.

## LOG rows

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-I683 | REST API | Requests with unknown or unreadable input, or without the right, answered 500 | **Fixed** (`fix/api-error-answers`). They answer 400, 401, 403 or 404. |
| MOD-I326 | REST API | `/api/preferences/**` answered 500, because the controller is never injected | **Fixed** (`fix/api-error-answers`). The addresses are removed. |
