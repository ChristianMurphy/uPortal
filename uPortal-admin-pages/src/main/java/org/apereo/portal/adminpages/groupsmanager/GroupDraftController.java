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

import static org.apereo.portal.adminpages.groupsmanager.GroupsController.nullToEmpty;
import static org.apereo.portal.adminpages.groupsmanager.GroupsController.redirectToGroup;

import java.util.List;
import javax.servlet.http.HttpSession;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.adminpages.Drafts;
import org.apereo.portal.adminpages.Notice;
import org.apereo.portal.adminpages.entityselector.EntitySelection;
import org.apereo.portal.adminpages.entityselector.EntitySelector;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlets.groupadmin.GroupAdministrationHelper;
import org.apereo.portal.portlets.groupadmin.GroupForm;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.security.IPerson;
import org.jspecify.annotations.Nullable;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * The steps that create a group in another one (details, members, review), and the step that
 * chooses the members of a group that exists. Nothing is saved before the last step.
 */
@AdminPage("groups-manager")
public class GroupDraftController {

    private final GroupAccess access;
    private final GroupAdministrationHelper helper;
    private final IGroupListHelper groupListHelper;
    private final EntitySelector entitySelector;
    private final Drafts drafts;

    GroupDraftController(
            GroupAccess access,
            GroupAdministrationHelper helper,
            IGroupListHelper groupListHelper,
            EntitySelector entitySelector,
            Drafts drafts) {
        this.access = access;
        this.helper = helper;
        this.groupListHelper = groupListHelper;
        this.entitySelector = entitySelector;
        this.drafts = drafts;
    }

    /* A new group */

    @GetMapping("/group/new")
    public String startGroup(@RequestParam String parent, AdminPageFrame page, Model model) {
        access.getParentGroup(page.getPerson(), parent);
        model.addAttribute("details", new GroupDetails());
        model.addAttribute("returnKey", parent);
        return "groups-manager/details";
    }

    @PostMapping("/group/new")
    public String saveFirstDetails(
            @RequestParam String parent,
            @ModelAttribute("details") GroupDetails details,
            BindingResult errors,
            AdminPageFrame page,
            HttpSession session,
            Model model) {
        final GroupForm parentGroup = access.getParentGroup(page.getPerson(), parent);
        details.validate(errors);
        if (errors.hasErrors()) {
            model.addAttribute("returnKey", parent);
            return "groups-manager/details";
        }
        final GroupDraft draft =
                GroupDraft.ofNewGroup(
                        parentGroup.getType(),
                        parent,
                        details,
                        newSelection(parentGroup.getType()));
        return redirect(page, drafts.add(session, draft), "/members");
    }

    @GetMapping("/draft/{draft}/details")
    public String editDetails(@PathVariable String draft, HttpSession session, Model model) {
        final GroupDraft group = drafts.get(session, draft, GroupDraft.class);
        model.addAttribute("draft", draft);
        model.addAttribute("details", group.getDetails());
        model.addAttribute("returnKey", group.getReturnKey());
        return "groups-manager/details";
    }

    @PostMapping("/draft/{draft}/details")
    public String saveDetails(
            @PathVariable String draft,
            AdminPageFrame page,
            @ModelAttribute("details") GroupDetails details,
            BindingResult errors,
            HttpSession session,
            Model model) {
        details.validate(errors);
        if (errors.hasErrors()) {
            model.addAttribute("draft", draft);
            model.addAttribute(
                    "returnKey", drafts.get(session, draft, GroupDraft.class).getReturnKey());
            return "groups-manager/details";
        }
        drafts.change(session, draft, GroupDraft.class, group -> group.setDetails(details));
        return redirect(page, draft, "/members");
    }

    @GetMapping("/draft/{draft}")
    public String review(@PathVariable String draft, HttpSession session, Model model) {
        model.addAttribute("draft", draft);
        final GroupDraft group = drafts.get(session, draft, GroupDraft.class);
        model.addAttribute("details", group.getDetails());
        model.addAttribute("members", group.getMembers().getNamesByKey());
        return "groups-manager/review";
    }

    @PostMapping("/draft/{draft}")
    public String create(
            @PathVariable String draft,
            AdminPageFrame page,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        final GroupDraft group = drafts.get(session, draft, GroupDraft.class);
        final String parentKey = group.getReturnKey();
        access.getParentGroup(page.getPerson(), parentKey);
        final GroupForm form = new GroupForm();
        form.setType(group.getType());
        form.setName(group.getDetails().getName());
        form.setDescription(group.getDetails().getDescription());
        form.setMembers(entitySelector.getSelected(group.getMembers(), page.getPerson()));
        final JsonEntityBean parent = groupListHelper.getEntity(group.getType(), parentKey, false);
        helper.createGroup(form, parent, page.getPerson());
        drafts.remove(session, draft);
        Notice.success(
                redirectAttributes, "admin.groups-manager.created", group.getDetails().getName());
        return redirectToGroup(page, redirectAttributes, parentKey);
    }

    /* The members, of a new group or of one that exists */

    @GetMapping("/group/members")
    public String startMembers(@RequestParam String key, AdminPageFrame page, HttpSession session) {
        final GroupForm group = access.getEditableGroup(page.getPerson(), key);
        final EntitySelection members = newSelection(group.getType());
        for (final JsonEntityBean member : group.getMembers()) {
            members.addStored(member);
        }
        return redirect(
                page,
                drafts.add(
                        session,
                        GroupDraft.ofGroup(
                                group.getType(), key, nullToEmpty(group.getName()), members)),
                "/members");
    }

    @GetMapping("/draft/{draft}/members")
    public String showMembers(
            @PathVariable String draft,
            @RequestParam(required = false) @Nullable String entity,
            @RequestParam(required = false) @Nullable String q,
            AdminPageFrame page,
            HttpSession session,
            Model model) {
        final GroupDraft group = drafts.get(session, draft, GroupDraft.class);
        model.addAttribute("path", "/draft/" + draft + "/members");
        model.addAttribute("name", group.getDetails().getName());
        model.addAttribute("isNew", group.getKey() == null);
        model.addAttribute(
                "selector", entitySelector.view(group.getMembers(), entity, q, page.getPerson()));
        return "groups-manager/members";
    }

    @PostMapping("/draft/{draft}/members")
    public String changeMembers(
            @PathVariable String draft,
            EntitySelector.Change change,
            AdminPageFrame page,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        final GroupDraft group = drafts.get(session, draft, GroupDraft.class);
        final String key = group.getKey();
        if (change.cancels()) {
            drafts.remove(session, draft);
            return redirectToGroup(page, redirectAttributes, group.getReturnKey());
        }
        if (change.goesBack() && key == null) {
            return redirect(page, draft, "/details");
        }
        final IPerson person = page.getPerson();
        drafts.change(
                session,
                draft,
                GroupDraft.class,
                changed -> entitySelector.apply(change, changed.getMembers(), person));
        if (!change.goesOn()) {
            change.addTo(redirectAttributes);
            return redirect(page, draft, "/members");
        }
        if (key == null) {
            return redirect(page, draft, "");
        }
        final GroupForm form = access.getEditableGroup(page.getPerson(), key);
        form.setMembers(entitySelector.getSelected(group.getMembers(), page.getPerson()));
        helper.updateGroupMembers(form, person);
        drafts.remove(session, draft);
        Notice.success(
                redirectAttributes, "admin.groups-manager.saved", nullToEmpty(form.getName()));
        return redirectToGroup(page, redirectAttributes, key);
    }

    /** A group holds groups and people, and a category holds categories and portlets. */
    private EntitySelection newSelection(String groupType) {
        final List<EntityEnum> types =
                EntityEnum.GROUP.toString().equalsIgnoreCase(groupType)
                        ? List.of(EntityEnum.GROUP, EntityEnum.PERSON)
                        : List.of(EntityEnum.CATEGORY, EntityEnum.PORTLET);
        return new EntitySelection(types, true, groupListHelper.getRootEntity(groupType))
                .withCustomGroups();
    }

    private static String redirect(AdminPageFrame page, String draft, String step) {
        return "redirect:" + page.getPath() + "/draft/" + draft + step;
    }
}
