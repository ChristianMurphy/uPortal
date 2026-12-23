/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.adminpages.permissioneditor;

import java.util.List;
import java.util.stream.Collectors;
import javax.servlet.http.HttpSession;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.adminpages.Notice;
import org.apereo.portal.adminpages.entityselector.EntitySelector;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlets.permissionsadmin.Assignment;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * The permission editor of an admin page, at {@value #PATH} below the page's own path. A page gets
 * it with a subclass that has the page's {@code @AdminPage} annotation and nothing else, and links
 * to {@link PermissionReference#getUrl(AdminPageFrame)}.
 */
public abstract class PermissionEditorController {

    static final String PATH = "/permission";
    static final String INHERIT = "INHERIT";

    private final PermissionEditor editor;

    protected PermissionEditorController(PermissionEditor editor) {
        this.editor = editor;
    }

    @GetMapping(PATH)
    public String showPermission(
            @RequestParam MultiValueMap<String, String> parameters,
            AdminPageFrame page,
            Model model) {
        model.addAttribute(
                "editor",
                editor.view(
                        getPermission(parameters),
                        values(parameters, "principal"),
                        page.getPerson()));
        return "permission-editor/show";
    }

    /**
     * Saves every choice that the user has changed. The form sends each principal with what it had
     * when the page was made and what it has now. A choice that wasn't touched is left alone, so it
     * doesn't undo what someone else has done in the meantime.
     */
    @PostMapping(PATH)
    public String savePermission(
            @RequestParam MultiValueMap<String, String> parameters,
            AdminPageFrame page,
            RedirectAttributes redirectAttributes) {
        final PermissionReference permission = getPermission(parameters);
        final List<String> principals = values(parameters, "principal");
        final List<String> before = values(parameters, "before");
        final List<String> after = values(parameters, "after");
        if (before.size() != principals.size() || after.size() != principals.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        editor.checkMayEdit(permission, page.getPerson());
        for (int i = 0; i < principals.size(); i++) {
            if (!before.get(i).equals(after.get(i))) {
                editor.assign(
                        permission, principals.get(i), toType(after.get(i)), page.getPerson());
            }
        }
        Notice.success(redirectAttributes, "admin.permission-editor.saved");
        return "redirect:" + permission.getUrl(page, principals);
    }

    @PostMapping(PATH + "/principals")
    public String startChoosing(
            @RequestParam MultiValueMap<String, String> parameters,
            AdminPageFrame page,
            HttpSession session) {
        final PermissionReference permission = getPermission(parameters);
        editor.checkMayEdit(permission, page.getPerson());
        final String draft =
                editor.drafts.add(
                        session,
                        new PrincipalsDraft(
                                permission, editor.newSelection(values(parameters, "principal"))));
        return redirectToPrincipals(page, draft);
    }

    @GetMapping(PATH + "/principals/{draft}")
    public String choosePrincipals(
            @PathVariable String draft,
            @RequestParam(required = false) @Nullable String entity,
            @RequestParam(required = false) @Nullable String q,
            AdminPageFrame page,
            HttpSession session,
            Model model) {
        final PrincipalsDraft principals = editor.drafts.get(session, draft, PrincipalsDraft.class);
        model.addAttribute("path", PATH + "/principals/" + draft);
        model.addAttribute(
                "selector",
                editor.entitySelector.view(
                        principals.getPrincipals(), entity, q, page.getPerson()));
        return "permission-editor/principals";
    }

    @PostMapping(PATH + "/principals/{draft}")
    public String changePrincipals(
            @PathVariable String draft,
            EntitySelector.Change change,
            AdminPageFrame page,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        final PrincipalsDraft principals = editor.drafts.get(session, draft, PrincipalsDraft.class);
        if (change.cancels()) {
            editor.drafts.remove(session, draft);
            return "redirect:" + principals.getPermission().getUrl(page);
        }
        editor.drafts.change(
                session,
                draft,
                PrincipalsDraft.class,
                changed ->
                        editor.entitySelector.apply(
                                change, changed.getPrincipals(), page.getPerson()));
        if (!change.goesOn() || principals.getPrincipals().isEmpty()) {
            change.addTo(redirectAttributes);
            return redirectToPrincipals(page, draft);
        }
        final List<String> chosen =
                editor.entitySelector.getSelected(principals.getPrincipals()).stream()
                        .map(JsonEntityBean::getPrincipalString)
                        .collect(Collectors.toList());
        editor.drafts.remove(session, draft);
        return "redirect:" + principals.getPermission().getUrl(page, chosen);
    }

    static boolean isOwn(Assignment.Type type) {
        return type == Assignment.Type.GRANT || type == Assignment.Type.DENY;
    }

    private static Assignment.Type toType(String value) {
        switch (value) {
            case "GRANT":
                return Assignment.Type.GRANT;
            case "DENY":
                return Assignment.Type.DENY;
            case INHERIT:
                return Assignment.Type.INHERIT_DENY;
            default:
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    private static String redirectToPrincipals(AdminPageFrame page, String draft) {
        return "redirect:" + page.getPath() + PATH + "/principals/" + draft;
    }

    private static PermissionReference getPermission(MultiValueMap<String, String> parameters) {
        return new PermissionReference(
                required(parameters, "owner"),
                required(parameters, "activity"),
                required(parameters, "target"),
                getBack(parameters));
    }

    /** Only a path below the page's own. Anything else is left out, and Back leads to the page. */
    private static String getBack(MultiValueMap<String, String> parameters) {
        final String back = parameters.getFirst("back");
        return back != null && back.startsWith("/") ? back : "";
    }

    private static String required(MultiValueMap<String, String> parameters, String name) {
        final String value = parameters.getFirst(name);
        if (value == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return value;
    }

    /** All values of the parameter. A List parameter would split a value at its commas. */
    private static List<String> values(MultiValueMap<String, String> parameters, String name) {
        return parameters.getOrDefault(name, List.of());
    }
}
