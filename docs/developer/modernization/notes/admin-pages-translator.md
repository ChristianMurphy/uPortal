# Handoff: Translator as an admin page

Branch `feat/admin-pages-translator` in uPortal and uPortal-start, on top of
`feat/admin-pages-tenant-manager-r3`.

## Who can translate what

| What | Who | Checked with |
| --- | --- | --- |
| Open the page | Portal Administrators and Portal Developers, as before | the portlet definition |
| The texts of a portlet | who may manage that portlet | `IAuthorizationPrincipal.canManage`, the `MANAGE` activities of `UP_PORTLET_PUBLISH` |
| The messages in the database | who has all permissions of the portal | `ALL_PERMISSIONS` of `UP_SYSTEM`. uPortal's data grants it to Portal Administrators only |

`TranslatorAccess` has both checks, and every GET and POST asks it. Portal Developers have no
`MANAGE` grant in uPortal's data. Their list is empty, and the page and UPGRADING-6.0 say why.

## Differences from the portlet

* It saves the fields that the user changed. The form has the values that it showed in hidden
  fields. `IPortletDefinitionDao.changeTranslations` locks the portlet and reads its texts again, so
  saves of the same moment wait for each other.
* A language without a text has no row in `UP_PORTLET_DEF_MDATA`. Hibernate doesn't load a row without a
  text, so an older one is deleted at the next save of that portlet.
* The languages have their region in the list, and the text fields have `lang` and `dir="auto"`.
* The kind, the language and the entry are in the URL. A Show button replaces the script that followed
  the two selects.
* The original title is above the translated one. It was missing.
* A text that is empty or the same as the original isn't stored. A later change of the original then
  shows in that language too.
* The form refuses a text that is too long for its column, and a message whose placeholder isn't
  complete.
* Add Message replaces the text of a message that has the same code and language.

## Evidence

Local portal on JDK 11 and HSQLDB, Chromium 1243.

* `translator.spec.ts` passed on the portlet (4 of 4). Tests that recorded the fault now expect the
  page to save, and new ones cover the rights with a user who manages portlets and one who doesn't,
  on GET and POST (7 of 7).
* axe finds nothing on the list and the two forms, and the layout checks pass at the six widths. The
  first run of both measured a 404 page, because `fr` isn't one of the portal's languages and `fr_FR`
  is. Both suites now fail when a page doesn't open.
* The replay found nothing new.
* On top of the shared search and Tenant Manager, the specs, axe and the widths passed again, on JDK 21.
  The spec also checks what the page says to a user who may not manage a portlet. The replay wasn't
  run again.

## Proposed LOG rows

| ID | Area | Finding | Status |
| --- | --- | --- | --- |
| MOD-I? | Import and export | The export of a portlet definition leaves out its translations, so an import into another portal loses them. This has been so since 4.0, whose exporter was the first with this XML format: `PortletDefinitionImporterExporter` never read the translations, which are in `UP_PORTLET_DEF_MDATA`. The format has no place for them. `portlet-definition-5.0.xsd` allows one `title`, `name` and `desc` without a language, as its older versions do. It matters more now that Translator saves. | **Open.** It needs an optional element in the schema, the exporter and the importer. |
| MOD-I? | Translator | A message in the database can be changed on the page and not deleted. | **Open.** `IMessageDao.deleteMessage` exists. |
