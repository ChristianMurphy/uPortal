# Remove the portlets that web components replaced

Topic `refactor/remove-converted-portlets` in both repositories, started from uPortal `29f02cb` and
uPortal-start `835cb4c`. It builds the conversion of old definitions that MOD-I133 left open, and then
deletes seven portlets. The Search portlet was already gone, but its old definitions had no
conversion either.

## The conversion

Before this topic, neither the import nor the copy tool changed a definition of a replaced portlet.
An import of 5.17's `favorites` definition published the old portlet again. An import of 5.17's
`search` definition published a channel without a portlet.

`WebComponentConversion` (uPortal-io-types) holds the rules. It uses the JDK only, so that the copy
tool can use the same class. That is the only uPortal class on the copy tool's classpath that it
calls, and its jar is there without its dependencies.

* **Import.** `ExternalPortletDefinitionUnmarshaller` converts the definition before it stores it.
* **Copy tool.** The rule `convert-portlets` in `from-5.17.rules` sets the changed, removed and added
  rows on the table mappings before the copy. Copy and verification read the source through the
  mappings. The verification compares converted rows, in a later `--verify-only` run too.

A setting that a component can't honor gives a warning with the fname. The conversion keeps every
preference.

## What was removed and what stays

| Portlet | Stays, and why |
| --- | --- |
| Favorites | `FavoritesUtils` (REST APIs, layout API, search), `modern-favorite.js` (options menu) |
| PopularPortlets | all its messages (the component) |
| ResetMyLayout | the `reset-user-layout` flow (User Administration), `IPersonLookupHelper.getSelf` (below) |
| SelfEditAccount | `UserAccountHelper`, `PersonFormValidator` and the `edit-account` flow (User Administration) |
| SessionTimeout | all its messages (the component) |
| UserLocale | `UserLocaleHelper` (REST API, Translator, `snooper` flow) |
| backgroundPreference | the images in `media/skins/common/backgroundImages` (the definition's data) |

Forgot Password, `reset-password`, `local-login` and Login are unchanged, and so are the
`person-lookup` and `entity-selector` flows.

Left alone on purpose:

* `IPersonLookupHelper.getSelf` has no caller in uPortal now. It is public API that a site's own flow
  may call.
* The `update-password` flow has no caller. It was dead before this topic: it creates
  `org.apereo.portal.portlets.password.AccountPasswordForm`, a class that doesn't exist (the class is
  in `portlets.account.selfedit`). It can be deleted with that package.

## Choices

* **Convert in the importer, without a 6.0 data version.** MOD-I133 proposed one with an XSLT upgrader. 5.17 exports
  version 5.0, which has an importer, so an upgrader would need a new version, schema and XSLT, and
  two copies of the rules. The importer converts files of versions 4.0, 4.3 and 5.0, and 5.17 can still
  read 6.0's exports. A new version can be added later.
* **The import doesn't create the Web Component type.** It fails with a message that says which file
  to import. A bulk import runs in parallel, and two definitions could create the type at once.
* **Unread preferences stay in the definition.** They are reported and have no effect.
* **`<webAppName>/uPortal</webAppName>` definitions aren't converted.** UPGRADING-6.0 says to change
  them first.
