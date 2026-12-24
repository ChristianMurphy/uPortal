# Admin pages

uPortal 6 turns its built-in admin portlets into Spring MVC pages with Thymeleaf under
`/uPortal/admin/` ([ADR 0012](../adr/0012-replace-built-in-portlets-before-the-jakarta-switch.md)).
The first is Toggle Resources Aggregation. This page explains how the pages work, then gives the
steps to convert the next portlet.

## Request handling

The code is in the module `uPortal-admin-pages`. A request goes through these steps:

1. `AdminPagesServlet` in `web.xml` gets every request under `/admin/`. Spring Security has already
   checked the CSRF token of a form post, as it does for every URL of the portal.
2. The first part of the path after `/admin/` is the fname of a portlet definition. The definition
   leads to a page, and the request goes to the controllers of that page. An fname that doesn't lead
   to a page gets 404.
3. `AdminPageAccessInterceptor` checks the user. The controller is called only when the user may see
   this very definition. A guest is sent to sign in and comes back afterwards. Any other user gets
   403.
4. The page's controller does its work and returns the name of a template, or redirects.
5. `AdminPageView` renders the template and keeps the output. It then forwards the request to
   `/p/<fname>/max/render.uP`, the URL of the definition's maximized channel.
6. The rendering pipeline renders the portal page as it does for any maximized portlet, with the
   header, navigation, footer and skin that the user has. `AdminPageChannelRenderer` puts the output
   of step 5 into the channel.

A controller can also answer without a template, such as with a `ResponseEntity` for a download.
That response has no portal page around it.

### The portlet stays in portlet.xml

A page keeps the entry of its portlet in `WEB-INF/portlet.xml`, with the same `portlet-name`:

```xml
<portlet>
    <portlet-name>ToggleResourcesAggregation</portlet-name>
    <display-name xml:lang="en">Toggle CSS/JavaScript Aggregation</display-name>
    <portlet-class>org.apereo.portal.adminpages.AdminPagePortlet</portlet-class>
    <init-param>
        <name>adminPage</name>
        <value>toggle-resources-aggregation</value>
    </init-param>
    ...
```

`adminPage` is the page's name, which its controllers have in `@AdminPage`. The portlet definitions of a site refer to the
`portlet-name`. They work without a change, with their permissions and their places in layouts. A
site doesn't import anything for the conversion, and the copy tool doesn't need a rule.

`AdminPagePortlet` doesn't render anything. It is there because the portlet registries need a class
for each entry.

### One page, several definitions

A site can publish a portlet more than once, with other preferences and permissions each time. Two
definitions of SQL Query show the data of two queries to two groups of users. The URL has the fname
of the definition for this reason, and a user who may see one of them gets 403 for the other.

A controller's method gets what belongs to the definition as arguments:

```java
@GetMapping
public String show(AdminPageFrame page, PortletPreferences preferences, Model model) {
    model.addAttribute("rows", queries.run(preferences.getValue("sql", null)));
    return "demo-page/show";
}
```

* `PortletPreferences` has the preferences of the definition and the defaults of `portlet.xml`. It is
  the type that a portlet's code already uses. These preferences are read only, and what a user has
  saved for themselves isn't in them.
* `AdminPageFrame` has the definition and `getPath()`, which is `/admin/<fname>`. Every link, form
  and redirect starts with it. The templates have the same object as `${adminPage}`.

A portlet with a `CONFIG` mode gets a view for it, because the portal doesn't render this mode of a
page. Its controller checks `IAuthorizationPrincipal.canConfigure` for each GET and POST, as
`PortletRendererImpl` does for a portlet. It saves the preferences that
`PortletPreferencesFactory.createDefinitionPreferences(id, false)` returns.

### How users reach a page

| From | What happens |
| --- | --- |
| `/admin/<fname>` | The page |
| `/p/<fname>`, with or without `/max`, and every link the portal makes to the maximized portlet: search results, favorites, the marketplace, the Portal Administration links | `AdminPagePermalinkInterceptor` redirects to the page |
| A form of the old portlet that was open during the upgrade | The same redirect. The form's data is not used |
| These URLs, for a user without permission | The portal answers as before. A guest gets the sign-in form, and other users get their home page |
| A tab that has the channel in its layout | The channel shows a link to the page, or what the page's `AdminPageChannel` gives it. The portlet showed its form there |

A few portlets have to be at hand on every page, such as the Exit button of a fragment's owner. Such
a page has an `AdminPageChannel` class, which gives the markup that the channel shows in
place of the link. The class is a component in `org.apereo.portal.portlet.rendering.adminpage`,
because the portal page is rendered outside the admin servlet. Its markup is in the portal page and
not in a shadow root, so it uses Bootstrap 5 and the skin's styles. `ExitFragmentAdministrationChannel`
is an example.

### Who may use a page

The permission is the one that guards the portlet: `BROWSE` or `SUBSCRIBE` in `UP_PORTLET_SUBSCRIBE`
on the portlet definition, with the lifecycle rules of the portlet (`IAuthorizationPrincipal.canRender`).

This check covers the page as a whole. Some portlets make finer checks, such as whether the user may
edit a group. The controller has to make these as well, for each GET and each POST.

### The shadow root and Bootstrap

The pages use Bootstrap 6 ([ADR 0014](../adr/0014-keep-bootstrap-and-target-bootstrap-6.md)), and
the portal page around them uses Bootstrap 5. `layout.html` puts each page into a shadow root with
`<template shadowrootmode="open">`, so neither stylesheet reaches the other side. The browser does
this without JavaScript. That needs Chrome or Edge 111, Firefox 123, or Safari 16.4. An older
browser shows the portal page with an empty channel. Some colors of the stylesheet, such as those of
a button under the pointer, need Chrome or Edge 122, Firefox 128, or Safari 18.

The stylesheet is `uPortal-webcomponents/src/pages/up-admin-pages.scss`. It has the same Bootstrap
parts and accessibility fixes as the web components. A page needs to know these things about a
shadow root:

* A link such as `href="#name"` doesn't find an element in it. To take the user to a field with an
  error, put `autofocus` on the field. Firefox and Safari ignore the attribute in a shadow root, so
  `modern-admin-page-focus.js` moves the focus there.
* A label, `aria-describedby` and other references work inside the page. They can't refer to an
  element of the portal page.
* A script finds the page's elements through the shadow root, such as
  `document.querySelector('.up-admin-page').shadowRoot`, and not through `document`.

A site changes the look of the pages by setting Bootstrap's custom properties on their element, such
as `.up-admin-page { --primary-bg: #8c1d40; }` in its skin.

### Rules that a test checks

`AdminPageTemplatesTest` reads every template. It fails when a template:

* writes a value without escaping it (`th:utext` or `[(...)]`), or runs one as an expression
  (`__...__`);
* has an inline script, an inline style or an event handler attribute;
* has a link, form or image whose address the template doesn't start itself, or uses `th:attr`,
  which can hide one;
* has text that doesn't come from a message;
* uses a message that lacks an English, Spanish or French text.

The rule for addresses allows a path such as `@{/api/groups}`, and the page's own URLs:
`@{${adminPage.path}}` or `@{|${adminPage.path}/items/${id}|}`. An address that comes from data can be
a script. When a page has to show such a link, its controller lets only `http:` and `https:` through,
and the page adds its expression to `CHECKED_ADDRESSES` in the test.

`AdminPageMessagesTest` fails when a message key that starts with `admin.` lacks one of the three
languages, also when only Java code uses the key.

`AdminPageRegistrationTest` fails when a page has a portlet entry without a controller, or the
other way round.

## Converting the next portlet

The example is a portlet `Demo` with the fname `demo-page`.

1. **Have a spec.** The portlet needs a characterisation spec under `tests/ux/admin` in
   uPortal-start that passes on the portlet. The same spec has to pass on the page.
2. **Read the flow.** List each view, each transition, each permission check, and what the flow
   keeps between requests. The checks in an `action-state` or a JSP are easy to miss.
3. **Write the controller** in `org.apereo.portal.adminpages.demopage`, a package of its own with a
   `package-info.java` that is `@NullMarked`:

   ```java
   @AdminPage("demo-page")
   public class DemoPageController {

       @GetMapping
       public String show(Model model) {
           return show(new DemoForm(), model);
       }

       @PostMapping
       public String save(
               @ModelAttribute("form") DemoForm form,
               BindingResult errors,
               AdminPageFrame page,
               Model model,
               RedirectAttributes redirectAttributes) {
           if (form.getName().isBlank()) {
               errors.rejectValue("name", "admin.demo-page.name-missing");
           }
           if (errors.hasErrors()) {
               return show(form, model);
           }
           service.save(form.getName());
           Notice.success(redirectAttributes, "admin.demo-page.saved", form.getName());
           return "redirect:" + page.getPath();
       }

       private String show(DemoForm form, Model model) {
           model.addAttribute("form", form);
           model.addAttribute("items", service.getItems());
           return "demo-page/show";
       }
   }
   ```

   * `@AdminPage` has the page's name from `portlet.xml`. The paths of the methods are relative to
     `/admin/<fname>`.
   * Only a POST changes data. It ends in a redirect when it succeeds. When the input is wrong, it
     shows the form again.
   * A form posts to the URL that shows it. After an error the browser stays at the URL of the POST,
     and a user who opens it again has to get the form. A second form of the page has a path of its
     own, such as `/edit`, with a `@GetMapping` and a `@PostMapping`.
   * Reuse the helper classes of the portlet. The module depends on `uPortal-portlets`, so
     `PortletAdministrationHelper` and `PortletPreferencesJsonDao` are at hand. A helper in another
     module needs a line in `uPortal-admin-pages/build.gradle`. Move a class out of the portlet's
     package only when it needs a portlet request.
   * Keep the state of a wizard in the session with `@SessionAttributes`, in a class that is
     `Serializable`, because a site can keep its sessions in Redis. State that fits in the URL or in
     hidden fields is better there: it survives two open tabs.
4. **Write the templates** in `src/main/resources/admin-pages/demo-page/`. Each starts with the
   license comment `<!--/* ... */-->` and this line, and has its content in an
   element with `th:fragment="content"`:

   ```html
   <html xmlns:th="http://www.thymeleaf.org" th:replace="~{layout :: page(~{::content})}">
   ```

   * The content is a `div`, because the portal page already has the main landmark.
   * `th:action="@{${adminPage.path}}"` with `method="post"` adds the CSRF field to a form.
   * Headings start at `h3`, because the portal page has the page's title as an `h2`.
   * Use Bootstrap 6 classes, such as `btn-solid theme-primary` and `alert theme-danger`.
   * The page has to work without JavaScript. Put a script that improves it in its own file.
   * A template that needs a part of Bootstrap that isn't in the stylesheet adds it to
     `up-admin-pages.scss`.
   * A word can break anywhere in a page (`overflow-wrap: anywhere`), so that a long name never makes it
     too wide. A table then squeezes its short columns until "Flush" takes two lines. The class
     `table-long-names` prevents that in a table of four columns with long names in the first. Another
     table needs a rule of its own in `up-admin-pages.scss`.
   * Don't link to another portlet in its `CONFIG` mode at `/p/<fname>/max/render.uP?pCm=config` when
     that portlet is also in a region of the page. It then shows the form in the region as well. The
     skin's portlet is in a region of every page and writes the skin's CSS, and the form took the place of
     the CSS. Open such a form in the portal's window instead. A link with `data-lightbox-url` does
     that, also inside a page, with the `EXCLUSIVE` state in the address.
5. **Add the messages** to `Messages.properties`, `Messages_es.properties` and
   `Messages_fr.properties` as `admin.demo-page.<name>`. Reuse a key that the JSPs already use when
   its text fits. Write each apostrophe twice. When you replace the key of a
   JSP, move its text in the other five languages (`de`, `ja`, `lv`, `mk` and `sv`) to the new key.
   Otherwise their users get English.
6. **Change the entry in `portlet.xml`**: the class becomes `AdminPagePortlet`, and the init parameter
   `adminPage` replaces `contextConfigLocation`.
7. **Write the controller's test** with `AdminPagesMvc`, which has the real servlet configuration
   and three users. Copy `ToggleResourcesAggregationControllerTest`. A page with preferences gets them
   from `AdminPagesMvc.publish`. Cover an administrator, a user
   without permission and a guest for every GET and POST, a POST without the CSRF token, and each
   finer permission check, which `AdminPagesMvc.permit` and `permitConfigure` give to a user. A text field also gets a value with accents, a non-Latin script and an
   emoji (MOD-D49).
8. **Remove the portlet**: its flow and JSPs under `WEB-INF/flows/`, its context under
   `properties/contexts/portlet/`, and the classes and messages that nothing else uses. Another flow
   can use a JSP or a subflow of yours, so search for its name first.
9. **Run the spec on the page**, then the replay. Register the differences that the replay finds. Add
   each view of the page to two lists in uPortal-start: `tests/a11y/key-pages.a11y.ts` for axe, and
   `tests/layout/pages.spec.ts` for the six widths. The layout checks also widen the spacing of the
   text (WCAG 1.4.12), and a view that fits at 320 pixels can still fail there.
10. **Tell the sites** in `docs/UPGRADING-6.0.md`: a site that has changed the JSPs has to move its
    changes to the templates.

## Parts that pages share

Several portlets used the flows `entity-selector`, `person-lookup` and `edit-permission`. These are now
parts that a page puts into its own templates and controllers. Each of them checks on the server
what the user may see and change. The page's own checks come on top of that.

`PickersTest`, `CustomGroupControllerTest` and `PermissionEditorControllerTest` have a small page with
each of them, which is a short example to copy.

### Steps and drafts

A task with several steps, such as creating a group, keeps what the user enters in a draft until the
last step saves it. `Drafts` holds the drafts in the session. The draft's id is in the URL of each
step, so two tabs don't disturb each other.

```java
final String id = drafts.add(session, new GroupDraft(...));          // the first step
return "redirect:" + page.getPath() + "/draft/" + id + "/members";

final GroupDraft draft = drafts.get(session, id, GroupDraft.class);  // a later step reads it
drafts.change(session, id, GroupDraft.class, d -> d.setName(name));  // and changes it
drafts.remove(session, id);                                          // the last step has saved it
```

* A draft's class is `Serializable`, because a site can keep its sessions in Redis. Change a draft only
  in `change`, or Redis doesn't get the change.
* When the draft is gone, such as after the Back button, the user is sent to the start of the page with
  a message. The controller doesn't have to do anything for this.
* The last step checks the permission again.

### Choosing people, groups, categories and portlets

`EntitySelector` and the template `entity-selector/selector.html` replace the flow `entity-selector`. A
draft holds an `EntitySelection`, which says what can be chosen and what was.

```java
model.addAttribute("path", "/draft/" + id + "/members");                                   // GET
model.addAttribute("selector", entitySelector.view(selection, entity, q, page.getPerson()));

entitySelector.apply(change, selection, page.getPerson());                                 // POST
```

The page's template puts it in, with its texts and the button that goes on:

```html
<div th:replace="~{entity-selector/selector :: selector(${path}, #{title}, #{subtitle}, #{next}, true)}"></div>
```

The template posts one of `add`, `remove`, `next`, `back` and `cancel`, which `EntitySelector.Change`
receives. The selector shows and accepts only what the user has permission to view.

* A selection that starts with something stored, such as the members of a group, gets it with
  `addStored`. An entry that the user may not view is only counted, and stays until the page stores the
  selection. Where only one can be chosen, the new choice
  replaces the old one.
* `getSelected(selection, page.getPerson())` gives the entities to store. It leaves out what was deleted,
  and what the user chose and may not view any more. Use it for everything that you store, and not the
  names of the selection.
* `getAdded` and `getRemoved` give only what the user changed in what was stored before. A page that
  changes something stored uses these, so that it keeps what others have changed in the meantime.
* When `next` was used and nothing is chosen, redirect to the same step with `change.addTo`. The
  selector then asks for a choice.

### Creating a custom group

The dialog "Add Custom Group" of the flow is a set of steps at `/custom-group`. The members of such a
group are the people who are in some groups and not in others. A page offers it with
`selection.withCustomGroups()` and this empty class:

```java
@AdminPage("demo-page")
public class DemoCustomGroupController extends CustomGroupController {
    public DemoCustomGroupController(CustomGroups customGroups) {
        super(customGroups);
    }
}
```

The selector shows the link in a local group or a PAGS group when the user has `CREATE_GROUP` on it and
`EDIT_GROUP` on all groups. The last step goes back to the selector. A page with the permission editor has these steps already and doesn't have this class.

### Finding a person

`PersonLookup` and the template `person-lookup/lookup.html` replace the flow `person-lookup`.

```java
model.addAttribute("lookup", personLookup.view(preferences, attribute, q, page.getPerson()));  // the search

final IPersonAttributes found = personLookup.find(username, page.getPerson());  // the page it links to
```

```html
<div th:replace="~{person-lookup/lookup :: lookup('', '/user')}"></div>
```

The first argument is the path that shows the lookup, and the second is the path that a person's link
leads to, with the parameter `username`. Both start after the page's own path. The preferences
`person-lookup.personLookup.queryAttributes` and `person-lookup.personLookup.queryAttributes.exclude`
of the page's definition choose the attributes to search. `find` answers 404 for a person whom the
user may not view.

### Changing who has a permission

`PermissionEditorController` replaces the flow `edit-permission`. A page gets the editor with this
empty class in its own package:

```java
@AdminPage("demo-page")
public class DemoPermissionController extends PermissionEditorController {
    public DemoPermissionController(PermissionEditor editor) {
        super(editor);
    }
}
```

The editor is at `/permission` and `/custom-group` below the page's path, so the page can't use these
paths for something else. The page links to `new PermissionReference(owner, activity, target, back).getUrl(page)`. The Back
link of the editor leads to `back`, which starts after the page's own path. It is left out when it
would lead out of the page (`AdminPageFrame.isPathOfPage`). The user needs
`VIEW_PERMISSIONS` to open the editor and `EDIT_PERMISSIONS` to save, as in Permissions
Administration. `PermissionAssignments` lists the permissions on a target or of a principal.

### The files that a conversion touches

| File | Shared with other conversions? |
| --- | --- |
| `uPortal-admin-pages/src/main/java/.../adminpages/<page>/` | No |
| `uPortal-admin-pages/src/main/resources/admin-pages/<page>/` | No |
| `uPortal-admin-pages/src/test/java/.../adminpages/<page>/` | No |
| `WEB-INF/flows/<page>/`, `contexts/portlet/<Portlet>-portlet.xml` (removed) | No |
| `WEB-INF/portlet.xml` | Yes, each conversion edits the entry of its own portlet |
| `Messages.properties`, `Messages_es.properties`, `Messages_fr.properties` | Yes, the keys of a page are next to each other |
| `uPortal-admin-pages/build.gradle` | Only when a page needs a module that no page used before |
| `docs/UPGRADING-6.0.md` | Yes, one section per page |
| `uPortal-webcomponents/src/pages/up-admin-pages.scss` | Only when a page needs another part of Bootstrap |

`web.xml`, the Spring contexts, `AdminPagesConfiguration` and `layout.html` don't change. The
controllers are found by their package.

### Changing a page at a site

A site puts a template of its own at the same path in its overlay, such as
`overlays/uPortal/src/main/resources/admin-pages/demo-page/show.html` in uPortal-start. The web
application's own classes come before its jars, so this copy is used.
