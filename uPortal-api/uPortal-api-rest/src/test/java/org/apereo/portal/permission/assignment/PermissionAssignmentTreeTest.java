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
package org.apereo.portal.permission.assignment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.apereo.portal.groups.ICompositeGroupService;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.portlets.permissionsadmin.Assignment;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionStore;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.GroupService;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

/** Two people with the same name are in Students, which is in Everyone. */
public class PermissionAssignmentTreeTest {

    private static final String OWNER = "UP_USERS";
    private static final String ACTIVITY = "VIEW_USER";
    private static final String TARGET = "amy";

    private final IGroupListHelper groupListHelper = mock(IGroupListHelper.class);
    private final IPermissionStore permissionStore = mock(IPermissionStore.class);
    private final IAuthorizationService authorizationService = mock(IAuthorizationService.class);
    private final ICompositeGroupService groups = mock(ICompositeGroupService.class);
    private final IPermission[] none = {};
    private MockedStatic<GroupService> groupService;
    private PermissionAssignmentTree tree;

    @Before
    public void setUp() {
        groupService = mockStatic(GroupService.class);
        groupService.when(GroupService::getCompositeGroupService).thenReturn(groups);
        final IEntityGroup everyone = group("Everyone");
        final IEntityGroup students = group("Students");
        parentsOf(everyone);
        parentsOf(students, everyone);
        person("kim1", students);
        person("kim2", students);
        when(permissionStore.select(any(), any(), any(), any(), any())).thenReturn(none);
        tree = new PermissionAssignmentTree(groupListHelper, permissionStore, authorizationService);
    }

    @After
    public void tearDown() {
        groupService.close();
    }

    private void parentsOf(IGroupMember member, IEntityGroup... parents) {
        when(groups.findParentGroups(member)).thenAnswer(call -> List.of(parents).iterator());
    }

    private IEntityGroup group(String name) {
        final IEntityGroup group = mock(IEntityGroup.class);
        when(group.getLocalKey()).thenReturn(name);
        when(group.getKey()).thenReturn(name);
        when(group.getName()).thenReturn(name);
        when(group.getLeafType()).thenAnswer(call -> IPerson.class);
        groupService.when(() -> GroupService.findGroup(name)).thenReturn(group);
        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        when(principal.getPrincipalString()).thenReturn("3." + name);
        when(authorizationService.newPrincipal(group)).thenReturn(principal);
        return group;
    }

    private void person(String userName, IEntityGroup parent) {
        final IGroupMember member = mock(IGroupMember.class);
        groupService
                .when(() -> GroupService.getGroupMember(userName, IPerson.class))
                .thenReturn(member);
        parentsOf(member, parent);
        final JsonEntityBean bean = new JsonEntityBean();
        bean.setEntityType(EntityEnum.PERSON);
        bean.setId(userName);
        bean.setName("Kim Lee");
        bean.setPrincipalString("2." + userName);
        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        when(principal.getPrincipalString()).thenReturn("2." + userName);
        when(groupListHelper.getEntityForPrincipal("2." + userName)).thenReturn(bean);
        when(groupListHelper.getPrincipalForEntity(bean)).thenReturn(principal);
    }

    private static IPermission permission(String type) {
        final IPermission permission = mock(IPermission.class);
        when(permission.getType()).thenReturn(type);
        return permission;
    }

    @Test
    public void nestsThePrincipalsInTheirGroups() {
        final IPermission grant = permission(IPermission.PERMISSION_TYPE_GRANT);
        when(permissionStore.select(OWNER, "3.Students", ACTIVITY, TARGET, null))
                .thenReturn(new IPermission[] {grant});

        final List<Assignment> roots =
                tree.getAssignments(List.of("2.kim1", "2.kim2", "2.gone"), OWNER, ACTIVITY, TARGET);

        assertEquals(1, roots.size());
        assertEquals("3.Everyone", roots.get(0).getPrincipalId());
        assertEquals(Assignment.Type.INHERIT_DENY, roots.get(0).getType());
        final Assignment students = roots.get(0).getChildren().iterator().next();
        assertEquals("3.Students", students.getPrincipalId());
        assertEquals(Assignment.Type.GRANT, students.getType());
        assertEquals(
                Set.of("2.kim1", "2.kim2"),
                students.getChildren().stream()
                        .map(Assignment::getPrincipalId)
                        .collect(Collectors.toSet()));
    }

    @Test
    public void replacesTheAssignmentOfAPrincipal() {
        final IPermission[] before = {permission(IPermission.PERMISSION_TYPE_GRANT)};
        when(permissionStore.select(OWNER, "2.kim1", ACTIVITY, TARGET, null)).thenReturn(before);

        assertTrue(tree.assign("2.kim1", OWNER, ACTIVITY, TARGET, Assignment.Type.DENY));

        verify(authorizationService).removePermissions(before);
        final ArgumentCaptor<IPermission[]> added = ArgumentCaptor.forClass(IPermission[].class);
        verify(authorizationService).addPermissions(added.capture());
        final IPermission permission = added.getValue()[0];
        assertEquals(OWNER, permission.getOwner());
        assertEquals("2.kim1", permission.getPrincipal());
        assertEquals(ACTIVITY, permission.getActivity());
        assertEquals(TARGET, permission.getTarget());
        assertEquals("DENY", permission.getType());
    }

    @Test
    public void onlyRemovesTheAssignmentForInherit() {
        assertTrue(tree.assign("2.kim1", OWNER, ACTIVITY, TARGET, Assignment.Type.INHERIT_GRANT));

        verify(authorizationService).removePermissions(none);
        verify(authorizationService, never()).addPermissions(any());
    }

    @Test
    public void changesNothingForAnUnknownPrincipal() {
        assertFalse(tree.assign("2.gone", OWNER, ACTIVITY, TARGET, Assignment.Type.GRANT));

        verifyNoInteractions(authorizationService);
        assertEquals(
                Collections.emptyList(),
                tree.getAssignments(List.of("2.gone"), OWNER, ACTIVITY, TARGET));
    }
}
