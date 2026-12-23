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
package org.apereo.portal.adminpages.groupsmanager;

import java.util.List;
import java.util.regex.Pattern;
import javax.servlet.http.HttpSession;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.adminpages.Drafts;
import org.apereo.portal.adminpages.Notice;
import org.apereo.portal.adminpages.entityselector.EntitySelection;
import org.apereo.portal.adminpages.entityselector.EntitySelector;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.jspecify.annotations.Nullable;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * The steps that create a custom group, whose members are the people who are in some groups and not
 * in others: its name, the groups to include, the groups to exclude, and a review.
 */
@AdminPage("groups-manager")
public class CustomGroupController {

    /** The steps of this page that offer a custom group. */
    private static final Pattern RETURN_TO =
            Pattern.compile("select/[0-9a-f-]{36}|draft/[0-9a-f-]{36}/members");

    /** The rule of PagsService, for a message at the field. */
    private static final Pattern NAME = Pattern.compile("[^\\p{Cc}/\\\\]{5,500}");

    /** The length of a description in PagsService. */
    private static final int MAX_DESCRIPTION = 500;

    private final GroupAccess access;
    private final CustomGroups customGroups;
    private final IGroupListHelper groupListHelper;
    private final EntitySelector entitySelector;
    private final Drafts drafts;
    private final MessageSource messageSource;

    CustomGroupController(
            GroupAccess access,
            CustomGroups customGroups,
            IGroupListHelper groupListHelper,
            EntitySelector entitySelector,
            Drafts drafts,
            MessageSource messageSource) {
        this.access = access;
        this.customGroups = customGroups;
        this.groupListHelper = groupListHelper;
        this.entitySelector = entitySelector;
        this.drafts = drafts;
        this.messageSource = messageSource;
    }

    @GetMapping("/custom-group")
    public String start(
            @RequestParam String parent,
            @RequestParam String from,
            AdminPageFrame page,
            Model model) {
        checkParent(parent, from, page);
        model.addAttribute("name", "");
        model.addAttribute("from", from);
        return "groups-manager/custom-name";
    }

    @PostMapping("/custom-group")
    public String saveName(
            @RequestParam String parent,
            @RequestParam String from,
            @RequestParam String name,
            AdminPageFrame page,
            HttpSession session,
            Model model) {
        checkParent(parent, from, page);
        if (!isValid(name)) {
            return showNameError(name, from, "admin.groups-manager.custom.name.invalid", model);
        }
        final CustomGroupDraft draft =
                new CustomGroupDraft(parent, from, name, newSelection(), newSelection());
        return redirect(page, drafts.add(session, draft), "/include");
    }

    @GetMapping("/custom-group/{draft}/{list:include|exclude}")
    public String showGroups(
            @PathVariable String draft,
            @PathVariable String list,
            @RequestParam(required = false) @Nullable String entity,
            @RequestParam(required = false) @Nullable String q,
            AdminPageFrame page,
            HttpSession session,
            Model model) {
        final CustomGroupDraft group = drafts.get(session, draft, CustomGroupDraft.class);
        model.addAttribute("draft", draft);
        model.addAttribute("list", list);
        model.addAttribute("name", group.getName());
        model.addAttribute(
                "selector",
                entitySelector.view(getSelection(group, list), entity, q, page.getPerson()));
        return "groups-manager/custom-groups";
    }

    @PostMapping("/custom-group/{draft}/{list:include|exclude}")
    public String changeGroups(
            @PathVariable String draft,
            @PathVariable String list,
            EntitySelector.Change change,
            AdminPageFrame page,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        final boolean include = "include".equals(list);
        final CustomGroupDraft group = drafts.get(session, draft, CustomGroupDraft.class);
        if (change.cancels() || change.goesBack() && include) {
            drafts.remove(session, draft);
            return "redirect:" + page.getPath() + "/" + group.getReturnTo();
        }
        drafts.change(
                session,
                draft,
                CustomGroupDraft.class,
                changed ->
                        entitySelector.apply(
                                change, getSelection(changed, list), page.getPerson()));
        if (change.goesBack()) {
            return redirect(page, draft, "/include");
        }
        if (change.goesOn()) {
            return redirect(page, draft, include ? "/exclude" : "");
        }
        change.addTo(redirectAttributes);
        return redirect(page, draft, "/" + list);
    }

    @GetMapping("/custom-group/{draft}")
    public String review(@PathVariable String draft, HttpSession session, Model model) {
        final CustomGroupDraft group = drafts.get(session, draft, CustomGroupDraft.class);
        model.addAttribute("draft", draft);
        model.addAttribute("name", group.getName());
        model.addAttribute("description", describe(group));
        model.addAttribute("incomplete", isIncomplete(group));
        return "groups-manager/custom-review";
    }

    @PostMapping("/custom-group/{draft}")
    public String create(
            @PathVariable String draft,
            @RequestParam String name,
            AdminPageFrame page,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes) {
        drafts.change(session, draft, CustomGroupDraft.class, group -> group.setName(name));
        final CustomGroupDraft group = drafts.get(session, draft, CustomGroupDraft.class);
        access.getParentGroup(page.getPerson(), group.getParentKey());
        if (isIncomplete(group)) {
            return redirect(page, draft, "");
        }
        if (!isValid(name)) {
            model.addAttribute("nameError", "admin.groups-manager.custom.name.invalid");
            return review(draft, session, model);
        }
        try {
            customGroups.create(
                    page.getPerson(),
                    group.getParentKey(),
                    name,
                    describe(group),
                    group.getIncludes().getNamesByKey().values(),
                    group.getExcludes().getNamesByKey().values());
        } catch (IllegalArgumentException e) {
            // The name was checked, so another group has it
            model.addAttribute("nameError", "admin.groups-manager.custom.name.taken");
            return review(draft, session, model);
        }
        drafts.remove(session, draft);
        Notice.success(redirectAttributes, "admin.groups-manager.created", name);
        redirectAttributes.addAttribute("entity", EntityEnum.GROUP + ":" + group.getParentKey());
        return "redirect:" + page.getPath() + "/" + group.getReturnTo();
    }

    private void checkParent(String parent, String from, AdminPageFrame page) {
        if (!RETURN_TO.matcher(from).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        final String type = access.getParentGroup(page.getPerson(), parent).getType();
        if (!EntityEnum.GROUP.toString().equalsIgnoreCase(type)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    private static boolean isValid(String name) {
        return !name.isBlank() && NAME.matcher(name).matches();
    }

    private static String showNameError(String name, String from, String error, Model model) {
        model.addAttribute("name", name);
        model.addAttribute("from", from);
        model.addAttribute("nameError", error);
        return "groups-manager/custom-name";
    }

    /** Without a test, everybody would be a member. */
    private static boolean isIncomplete(CustomGroupDraft group) {
        return group.getIncludes().isEmpty() && group.getExcludes().isEmpty();
    }

    /** Says who is in the group. It is stored, so it is in the language of whoever creates it. */
    private String describe(CustomGroupDraft group) {
        final String includes = String.join(", ", group.getIncludes().getNamesByKey().values());
        final String excludes = String.join(", ", group.getExcludes().getNamesByKey().values());
        final String key;
        if (excludes.isEmpty()) {
            key = "admin.groups-manager.custom.members.of";
        } else if (includes.isEmpty()) {
            key = "admin.groups-manager.custom.members.not.of";
        } else {
            key = "admin.groups-manager.custom.members.of.but.not.of";
        }
        final String description =
                messageSource.getMessage(
                        key,
                        includes.isEmpty()
                                ? new Object[] {excludes}
                                : new Object[] {includes, excludes},
                        LocaleContextHolder.getLocale());
        return description.codePointCount(0, description.length()) <= MAX_DESCRIPTION
                ? description
                : description.substring(0, description.offsetByCodePoints(0, MAX_DESCRIPTION - 1))
                        + "…";
    }

    private static EntitySelection getSelection(CustomGroupDraft group, String list) {
        return "include".equals(list) ? group.getIncludes() : group.getExcludes();
    }

    private EntitySelection newSelection() {
        final String type = EntityEnum.GROUP.toString();
        return new EntitySelection(
                List.of(EntityEnum.GROUP), true, groupListHelper.getRootEntity(type));
    }

    private static String redirect(AdminPageFrame page, String draft, String step) {
        return "redirect:" + page.getPath() + "/custom-group/" + draft + step;
    }
}
