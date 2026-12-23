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
package org.apereo.portal.layout.dlm.providers;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.layout.dlm.Evaluator;
import org.apereo.portal.layout.dlm.FragmentDefinition;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.provider.PersonImpl;
import org.apereo.portal.services.GroupService;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;

/** The audience of a fragment when one of its groups was deleted. */
public class MissingGroupTest {
    private MockedStatic<GroupService> groupService;
    private final IGroupMember person = mock(IGroupMember.class);

    @Before
    public void setUp() {
        groupService = mockStatic(GroupService.class);
        groupService
                .when(() -> GroupService.getGroupMember(any(EntityIdentifier.class)))
                .thenReturn(person);
    }

    @After
    public void tearDown() {
        groupService.close();
    }

    @Test
    public void doesNotKeepAnyoneFromSigningIn() {
        assertFalse(isShown(missing()));
        assertFalse(isShown(paren(Paren.Type.OR, missing(), group("other", false))));
    }

    @Test
    public void showsTheFragmentToTheMembersOfTheOtherGroups() {
        assertTrue(isShown(paren(Paren.Type.OR, missing(), group("mine", true))));
        assertTrue(isShown(paren(Paren.Type.OR, group("mine", true), missing())));
    }

    @Test
    public void showsTheFragmentToNobodyElse() {
        assertFalse(isShown(paren(Paren.Type.NOT, missing())));
        assertFalse(isShown(paren(Paren.Type.NOT, missing(), group("other", false))));
        assertFalse(isShown(paren(Paren.Type.AND, missing(), group("mine", true))));
        assertFalse(
                isShown(
                        paren(
                                Paren.Type.AND,
                                group("mine", true),
                                paren(Paren.Type.NOT, missing()))));
        assertFalse(
                isShown(
                        paren(
                                Paren.Type.NOT,
                                paren(Paren.Type.AND, missing(), group("mine", true)))));
    }

    /** These have the same answer whoever was in the missing group. */
    @Test
    public void usesTheAnswerThatTheGroupCouldNotHaveChanged() {
        assertFalse(isShown(paren(Paren.Type.NOT, missing(), group("mine", true))));
        assertTrue(
                isShown(
                        paren(
                                Paren.Type.NOT,
                                paren(Paren.Type.AND, missing(), group("other", false)))));
    }

    private static boolean isShown(Evaluator audience) {
        final FragmentDefinition fragment = new FragmentDefinition("Marketing") {};
        fragment.addEvaluator(audience);
        return fragment.isApplicable(new PersonImpl());
    }

    private static Paren paren(Paren.Type type, Evaluator... evaluators) {
        final Paren paren = new Paren(type);
        for (final Evaluator evaluator : evaluators) {
            paren.addEvaluator(evaluator);
        }
        return paren;
    }

    private Evaluator missing() {
        final Evaluator evaluator = group("deleted", false);
        groupService.when(() -> GroupService.findGroup("local.deleted")).thenReturn(null);
        return evaluator;
    }

    private Evaluator group(String name, boolean isMember) {
        final String key = "local." + name;
        final IEntityGroup group = mock(IEntityGroup.class);
        groupService
                .when(() -> GroupService.searchForGroups(eq(name), any(), eq(IPerson.class)))
                .thenReturn(new EntityIdentifier[] {new EntityIdentifier(key, IEntityGroup.class)});
        groupService.when(() -> GroupService.findGroup(key)).thenReturn(group);
        when(person.isDeepMemberOf(group)).thenReturn(isMember);
        return new GroupMembershipEvaluator("deepMemberOf", name);
    }
}
