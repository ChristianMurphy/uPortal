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
package org.apereo.portal.groups;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.Collections;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.support.GenericApplicationContext;

/** Which answers are stored when somebody signs in while the groups of a person are read. */
public class SignInDuringAReadOfGroupsTest {

    private final GenericApplicationContext context = new GenericApplicationContext();
    private final ConcurrentMapCacheManager cacheManager = new ConcurrentMapCacheManager();
    private final LocalGroupsCacheAuthenticationListener listener =
            new LocalGroupsCacheAuthenticationListener();
    private MockedStatic<EntityTypesLocator> entityTypes;
    private MockedStatic<ApplicationContextLocator> appContext;
    private MockedStatic<GroupService> groupService;
    private Runnable duringTheRead;

    @Before
    public void setUp() {
        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(any())).thenReturn(2);
        entityTypes = mockStatic(EntityTypesLocator.class);
        entityTypes.when(EntityTypesLocator::getEntityTypes).thenReturn(types);
        context.getBeanFactory().registerSingleton("cacheManager", cacheManager);
        context.refresh();
        appContext = mockStatic(ApplicationContextLocator.class);
        appContext.when(ApplicationContextLocator::getApplicationContext).thenReturn(context);
        final ICompositeGroupService composite = mock(ICompositeGroupService.class);
        when(composite.findParentGroups(any()))
                .thenAnswer(
                        call -> {
                            duringTheRead.run();
                            return Collections.emptyIterator();
                        });
        groupService = mockStatic(GroupService.class);
        groupService.when(GroupService::getCompositeGroupService).thenReturn(composite);
        listener.setCacheManager(cacheManager);
    }

    @After
    public void tearDown() {
        groupService.close();
        appContext.close();
        entityTypes.close();
        context.close();
    }

    @Test
    public void ofAnotherPersonStoresTheAnswer() {
        assertNotNull(storedAfterRead("ofAnother", () -> signIn("somebody")));
    }

    @Test
    public void ofTheSamePersonDoesNotStoreTheAnswer() {
        assertNull(storedAfterRead("ofTheSame", () -> signIn("ofTheSame")));
    }

    @Test
    public void aChangeOfGroupsDoesNotStoreTheAnswer() {
        assertNull(storedAfterRead("change", () -> ParentGroupsCacheGuard.changed(() -> {})));
    }

    /** The guard keeps a limited number of sign-ins, and none is lost with that. */
    @Test
    public void ofTheSamePersonBeforeManyOthersDoesNotStoreTheAnswer() {
        assertNull(
                storedAfterRead(
                        "beforeMany",
                        () -> {
                            signIn("beforeMany");
                            for (int i = 0; i < ParentGroupsCacheGuard.MAX_MEMBERS; i++) {
                                ParentGroupsCacheGuard.memberChanged("other" + i, () -> {});
                            }
                        }));
    }

    private void signIn(String userName) {
        final IPerson person = PersonFactory.createPerson();
        person.setAttribute(IPerson.USERNAME, userName);
        listener.userAuthenticated(person);
    }

    private Cache.ValueWrapper storedAfterRead(String userName, Runnable meanwhile) {
        duringTheRead = meanwhile;
        final IGroupMember member = new EntityImpl(userName, IPerson.class);
        member.getParentGroups();
        return cacheManager
                .getCache("org.apereo.portal.groups.GroupMemberImpl.parentGroups")
                .get(member.getUnderlyingEntityIdentifier());
    }
}
