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

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.apereo.portal.adminpages.Drafts;
import org.apereo.portal.adminpages.entityselector.EntitySelection;
import org.apereo.portal.adminpages.entityselector.EntitySelector;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.assignment.PermissionAssignmentTree;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTarget;
import org.apereo.portal.permission.target.IPermissionTargetProvider;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.portlets.permissionsadmin.Assignment;
import org.apereo.portal.portlets.permissionsadmin.IPermissionAdministrationHelper;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.RuntimeAuthorizationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * What the {@link PermissionEditorController} of every page does. Each method that shows or changes
 * assignments checks that the user may view or edit permissions, whatever the page has checked.
 */
@Component
public class PermissionEditor {

    /** The number of an entity type and a key, such as {@code 3.local.1}. */
    private static final Pattern PRINCIPAL = Pattern.compile("\\d+\\..+");

    final EntitySelector entitySelector;
    final Drafts drafts;
    private final IPermissionOwnerDao permissionOwnerDao;
    private final IPermissionTargetProviderRegistry targetProviderRegistry;
    private final IPermissionAdministrationHelper helper;
    private final PermissionAssignmentTree assignmentTree;
    private final IGroupListHelper groupListHelper;

    public PermissionEditor(
            EntitySelector entitySelector,
            Drafts drafts,
            IPermissionOwnerDao permissionOwnerDao,
            IPermissionTargetProviderRegistry targetProviderRegistry,
            IPermissionAdministrationHelper helper,
            PermissionAssignmentTree assignmentTree,
            IGroupListHelper groupListHelper) {
        this.entitySelector = entitySelector;
        this.drafts = drafts;
        this.permissionOwnerDao = permissionOwnerDao;
        this.targetProviderRegistry = targetProviderRegistry;
        this.helper = helper;
        this.assignmentTree = assignmentTree;
        this.groupListHelper = groupListHelper;
    }

    /**
     * The people and groups with an assignment, and the others that the user has chosen.
     *
     * @param chosen principal strings from the URL
     */
    View view(PermissionReference permission, Collection<String> chosen, IPerson person) {
        checkMayView(permission, person);
        final Found found = find(permission);
        final Set<String> principals =
                new LinkedHashSet<>(
                        helper.getCurrentPrincipals(
                                found.owner, found.activity, permission.getTarget()));
        chosen.stream()
                .filter(principal -> PRINCIPAL.matcher(principal).matches())
                .forEach(principals::add);
        return new View(
                permission,
                found.activity.getName(),
                found.target.getName(),
                assignmentTree.getAssignments(
                        principals,
                        permission.getOwner(),
                        permission.getActivity(),
                        permission.getTarget()),
                helper.canEditPermission(person, permission.getTarget()));
    }

    /** Checks that the user may change the assignments of this permission, and that it exists. */
    void checkMayEdit(PermissionReference permission, IPerson person) {
        checkMayView(permission, person);
        if (!helper.canEditPermission(person, permission.getTarget())) {
            throw new RuntimeAuthorizationException(person, "EDIT_PERMISSIONS", "ALL");
        }
        find(permission);
    }

    /** Grants or denies the permission, or leaves the principal with what it inherits. */
    void assign(
            PermissionReference permission,
            String principal,
            Assignment.Type type,
            IPerson person) {
        checkMayEdit(permission, person);
        if (!PRINCIPAL.matcher(principal).matches()
                || !assignmentTree.assign(
                        principal,
                        permission.getOwner(),
                        permission.getActivity(),
                        permission.getTarget(),
                        type)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    /** The selection of people and groups that starts with these principals. */
    EntitySelection newSelection(Collection<String> principals) {
        final EntitySelection selection =
                new EntitySelection(
                        List.of(EntityEnum.GROUP, EntityEnum.PERSON),
                        true,
                        groupListHelper.getRootEntity(EntityEnum.GROUP.toString()));
        for (final String principal : principals) {
            final JsonEntityBean entity =
                    PRINCIPAL.matcher(principal).matches()
                            ? groupListHelper.getEntityForPrincipal(principal)
                            : null;
            if (entity != null) {
                selection.add(entity);
            }
        }
        return selection;
    }

    private void checkMayView(PermissionReference permission, IPerson person) {
        if (!helper.canViewPermission(person, permission.getTarget())) {
            throw new RuntimeAuthorizationException(person, "VIEW_PERMISSIONS", "ALL");
        }
    }

    private Found find(PermissionReference permission) {
        final IPermissionOwner owner = permissionOwnerDao.getPermissionOwner(permission.getOwner());
        final IPermissionActivity activity =
                owner != null
                        ? permissionOwnerDao.getPermissionActivity(
                                permission.getOwner(), permission.getActivity())
                        : null;
        final IPermissionTargetProvider provider =
                activity != null
                        ? targetProviderRegistry.getTargetProvider(activity.getTargetProviderKey())
                        : null;
        final IPermissionTarget target =
                provider != null ? provider.getTarget(permission.getTarget()) : null;
        if (owner == null || activity == null || target == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return new Found(owner, activity, target);
    }

    private static final class Found {

        private final IPermissionOwner owner;
        private final IPermissionActivity activity;
        private final IPermissionTarget target;

        private Found(
                IPermissionOwner owner, IPermissionActivity activity, IPermissionTarget target) {
            this.owner = owner;
            this.activity = activity;
            this.target = target;
        }
    }

    /** What the template shows. */
    public static final class View {

        private final PermissionReference permission;
        private final String activityName;
        private final String targetName;
        private final List<Assignment> assignments;
        private final boolean editable;

        private View(
                PermissionReference permission,
                String activityName,
                String targetName,
                List<Assignment> assignments,
                boolean editable) {
            this.permission = permission;
            this.activityName = activityName;
            this.targetName = targetName;
            this.assignments = assignments;
            this.editable = editable;
        }

        public PermissionReference getPermission() {
            return permission;
        }

        public String getActivityName() {
            return activityName;
        }

        public String getTargetName() {
            return targetName;
        }

        /** The roots of the tree of people and groups. */
        public List<Assignment> getAssignments() {
            return assignments;
        }

        /** Whether the user may change the assignments. */
        public boolean isEditable() {
            return editable;
        }

        /** What the principal has itself: {@code GRANT}, {@code DENY} or {@code INHERIT}. */
        public String own(Assignment assignment) {
            return PermissionEditorController.isOwn(assignment.getType())
                    ? assignment.getType().toString()
                    : PermissionEditorController.INHERIT;
        }
    }
}
