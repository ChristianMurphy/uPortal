# Admin pages

uPortal 6 turns its built-in admin portlets into Spring MVC pages with Thymeleaf under
`/uPortal/admin/` ([ADR 0012](../adr/0012-replace-built-in-portlets-before-the-jakarta-switch.md)).
The first is Toggle Resources Aggregation. This page explains how the pages work, then gives the
steps to convert the next portlet.

## Request handling

The code is in the module `uPortal-admin-pages`. A request goes through these steps:

1. `AdminPagesServlet` in `web.xml` gets every request under `/admin/`. Spring Security has already
   checked the CSRF token of a form post, as it does for every URL of the portal.
2. `AdminPageAccessInterceptor` checks the user. The controller is called only when the user may see
   the portlet that the page replaces. A guest is sent to sign in and comes back afterwards. Any
   other user gets 403.
3. The page's controller does its work and returns the name of a template, or redirects.
4. `AdminPageView` renders the template and keeps the output. It then forwards the request to
   `/p/<fname>/max/render.uP`, the URL of the page's maximized channel.
5. The rendering pipeline renders the portal page as it does for any maximized portlet, with the
   header, navigation, footer and skin that the user has. `AdminPageChannelRenderer` puts the output
   of step 4 into the channel.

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

`adminPage` is the page's path under `/admin/`. The portlet definitions of a site refer to the
`portlet-name`. They work without a change, with their permissions and their places in layouts. A
site doesn't import anything for the conversion, and the copy tool doesn't need a rule.

`AdminPagePortlet` doesn't render anything. It is there because the portlet registries need a class
for each entry.

### How users reach a page

| From | What happens |
| --- | --- |
| `/admin/<page>` | The page |
| `/p/<fname>`, with or without `/max`, and every link the portal makes to the maximized portlet: search results, favorites, the marketplace, the Portal Administration links | `AdminPagePermalinkInterceptor` redirects to the page |
| The same URLs, for a user without permission | The portal answers as before. A guest gets the sign-in form, and other users get their home page |
| A tab that has the channel in its layout | The channel shows a link to the page |

### Who may use a page

The permission is the one that guards the portlet: `BROWSE` or `SUBSCRIBE` in `UP_PORTLET_SUBSCRIBE`
on the portlet definition, with the lifecycle rules of the portlet (`IAuthorizationPrincipal.canRender`).
When a site has published the portlet more than once, one definition that the user may see is enough.

This check covers the page as a whole. Some portlets make finer checks, such as whether the user may
edit a group. The controller has to make these as well, for each GET and each POST.

### The shadow root and Bootstrap

The pages use Bootstrap 6 ([ADR 0014](../adr/0014-keep-bootstrap-and-target-bootstrap-6.md)), and
the portal page around them uses Bootstrap 5. `layout.html` puts each page into a shadow root with
`<template shadowrootmode="open">`, so neither stylesheet reaches the other side. The browser does
this without JavaScript. The pages and their stylesheet need Chrome or Edge 123, Firefox 123, or
Safari 17.5, all from 2024 or earlier. A browser without declarative shadow roots shows an empty
page.

The stylesheet is `uPortal-webcomponents/src/pages/up-admin-pages.scss`. It has the same Bootstrap
parts and accessibility fixes as the web components. A page needs to know these things about a
shadow root:

* A link such as `href="#name"` doesn't find an element in it. To take the user to a field with an
  error, put `autofocus` on the field.
* A label, `aria-describedby` and other references work inside the page. They can't refer to an
  element of the portal page.
* A script finds the page's elements through the shadow root, such as
  `document.querySelector('.up-admin-page').shadowRoot`, and not through `document`.

A site changes the look of the pages by setting Bootstrap's custom properties on their element, such
as `.up-admin-page { --primary-bg: #8c1d40; }` in its skin.

### Rules that a test checks

`AdminPageTemplatesTest` reads every template. It fails when a template:

* writes a value without escaping it (`th:utext` or `[(...)]`);
* has an inline script, an inline style or an event handler attribute;
* has text that doesn't come from a message;
* uses a message that lacks an English, Spanish or French text.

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
   @Controller
   @RequestMapping("/demo-page")
   public class DemoPageController {

       @GetMapping
       public String show(Model model) {
           model.addAttribute("items", service.getItems());
           return "demo-page/show";
       }

       @PostMapping("/save")
       public String save(@RequestParam String name, RedirectAttributes redirectAttributes) {
           service.save(name);
           Notice.success(redirectAttributes, "admin.demo-page.saved", name);
           return "redirect:/admin/demo-page";
       }
   }
   ```

   * The mapping of the class starts with the page's path. The interceptor finds the page by it, and
     refuses a controller whose mapping starts with anything else.
   * Only a POST changes data. It ends in a redirect when it succeeds. When the input is wrong, it
     shows the form again.
   * Reuse the helper classes of the portlet. Move a class out of the portlet's package only when it
     needs the portlet API.
   * Keep what a user enters in several steps in a draft, as "Steps and drafts" below explains.
4. **Write the templates** in `src/main/resources/admin-pages/demo-page/`. Each starts with the
   license comment `<!--/* ... */-->` and this line, and has its content in an
   element with `th:fragment="content"`:

   ```html
   <html xmlns:th="http://www.thymeleaf.org" th:replace="~{layout :: page(~{::content})}">
   ```

   * The content is a `div`, because the portal page already has the main landmark.
   * `th:action="@{/admin/demo-page/save}"` with `method="post"` adds the CSRF field to a form.
   * Headings start at `h3`, because the portal page has the page's title as an `h2`.
   * Thymeleaf runs `th:insert` and `th:replace` before `th:each` on the same element. Put the
     fragment into an element inside the one that repeats.
   * Use Bootstrap 6 classes, such as `btn-solid theme-primary` and `alert theme-danger`.
   * The page has to work without JavaScript. Put a script that improves it in its own file.
   * A template that needs a part of Bootstrap that isn't in the stylesheet adds it to
     `up-admin-pages.scss`.
5. **Add the messages** to `Messages.properties`, `Messages_es.properties` and
   `Messages_fr.properties` as `admin.demo-page.<name>`. Reuse a key that the JSPs already use when
   its text fits. Write each apostrophe twice.
6. **Change the entry in `portlet.xml`**: the class becomes `AdminPagePortlet`, and the init parameter
   `adminPage` replaces `contextConfigLocation`.
7. **Write the controller's test** with `AdminPagesMvc`, which has the real servlet configuration
   and three users. Copy `ToggleResourcesAggregationControllerTest`. Cover an administrator, a user
   without permission and a guest for every GET and POST, a POST without the CSRF token, and each
   finer permission check. A text field also gets a value with accents, a non-Latin script and an
   emoji (MOD-D49).
8. **Remove the portlet**: its flow and JSPs under `WEB-INF/flows/`, its context under
   `properties/contexts/portlet/`, and the classes and messages that nothing else uses. Another flow
   can use a JSP or a subflow of yours, so search for its name first.
9. **Run the spec on the page**, then an axe check of each of its views (`tests/a11y` in
   uPortal-start) and the replay. Register the differences that the replay finds.
10. **Tell the sites** in `docs/UPGRADING-6.0.md`: a site that has changed the JSPs has to move its
    changes to the templates.

### Steps and drafts

A task with several steps, such as creating a group, keeps what the user enters in a draft until the
last step saves it. `Drafts` holds the drafts in the session. The draft's id is in the URL of each
step, so two tabs don't disturb each other.

```java
final String id = drafts.add(session, new GroupDraft(...));          // the first step
return "redirect:/admin/groups-manager/draft/" + id + "/members";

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

`EntitySelector` and the template `entity-selector/selector.html` replace the flow `entity-selector`,
which Permissions Administration and Portlet Administration use as well. A draft holds an
`EntitySelection`, which says what can be chosen and what was. `GroupsController.select` and
`changeSelection` are a short example:

```java
model.addAttribute("selector", entitySelector.view(selection, entity, q, person));  // GET
entitySelector.apply(change, selection, person);                                    // POST
```

The template posts one of `add`, `remove`, `next`, `back` and `cancel`, which `EntitySelector.Change`
receives. The selector shows and accepts only what the user has permission to view. The helpers in
`tests/ux/utils/ux-admin-utils.ts` (uPortal-start) work with the flow and with this template.

### The files that a conversion touches

| File | Shared with other conversions? |
| --- | --- |
| `uPortal-admin-pages/src/main/java/.../adminpages/<page>/` | No |
| `uPortal-admin-pages/src/main/resources/admin-pages/<page>/` | No |
| `uPortal-admin-pages/src/test/java/.../adminpages/<page>/` | No |
| `WEB-INF/flows/<page>/`, `contexts/portlet/<Portlet>-portlet.xml` (removed) | No |
| `WEB-INF/portlet.xml` | Yes, each conversion edits the entry of its own portlet |
| `Messages.properties`, `Messages_es.properties`, `Messages_fr.properties` | Yes, the keys of a page are next to each other |
| `docs/UPGRADING-6.0.md` | Yes, one section per page |
| `uPortal-webcomponents/src/pages/up-admin-pages.scss` | Only when a page needs another part of Bootstrap |

`web.xml`, the Spring contexts, `AdminPagesConfiguration` and `layout.html` don't change. The
controllers are found by their package.

### Changing a page at a site

A site puts a template of its own at the same path in its overlay, such as
`overlays/uPortal/src/main/resources/admin-pages/demo-page/show.html` in uPortal-start. The web
application's own classes come before its jars, so this copy is used.
