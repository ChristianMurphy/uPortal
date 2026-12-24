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
package org.apereo.portal.user;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.Serializable;
import java.util.Collections;
import java.util.Locale;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import org.apache.commons.lang3.SerializationUtils;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.i18n.ILocaleStore;
import org.apereo.portal.i18n.LocaleManagerFactory;
import org.apereo.portal.i18n.SessionLocales;
import org.apereo.portal.layout.IUserLayoutManager;
import org.apereo.portal.layout.IUserLayoutStore;
import org.apereo.portal.layout.UserLayoutManagerFactory;
import org.apereo.portal.layout.profile.IProfileMapper;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.url.IPortalRequestUtils;
import org.junit.Before;
import org.junit.Test;
import org.springframework.mock.web.MockHttpServletRequest;

public class UserInstanceManagerImplTest {

    private final UserInstanceManagerImpl manager = new UserInstanceManagerImpl();

    @Before
    public void setUp() throws Exception {
        final IPortalRequestUtils portalRequestUtils = mock(IPortalRequestUtils.class);
        when(portalRequestUtils.getOriginalPortalRequest(any(HttpServletRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        final IPerson guest = mock(IPerson.class);
        final IPersonManager personManager = mock(IPersonManager.class);
        when(personManager.getPerson(any(HttpServletRequest.class))).thenReturn(guest);
        final ILocaleStore localeStore = mock(ILocaleStore.class);
        when(localeStore.getUserLocales(guest)).thenReturn(new Locale[0]);
        final IUserLayoutStore layoutStore = mock(IUserLayoutStore.class);
        when(layoutStore.getUserProfileByFname(any(), any())).thenReturn(mock(IUserProfile.class));
        final UserLayoutManagerFactory layoutManagers = mock(UserLayoutManagerFactory.class);
        when(layoutManagers.getUserLayoutManager(any(), any()))
                .thenReturn(mock(IUserLayoutManager.class));

        manager.setPortalRequestUtils(portalRequestUtils);
        manager.setPersonManager(personManager);
        manager.setLocaleStore(localeStore);
        manager.setLocaleManagerFactory(new LocaleManagerFactory());
        manager.setProfileMapper(mock(IProfileMapper.class));
        manager.setUserLayoutStore(layoutStore);
        manager.setUserLayoutManagerFactory(layoutManagers);
    }

    /** As with sessions in Redis: the session comes back without its user instance. */
    @Test
    public void aGuestsLanguageLastsInAStoredSession() {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        SessionLocales.choose(
                request,
                manager.getUserInstance(request).getLocaleManager(),
                Collections.singletonList(Locale.FRENCH));

        final MockHttpServletRequest next = new MockHttpServletRequest();
        for (String name : Collections.list(request.getSession().getAttributeNames())) {
            next.getSession().setAttribute(name, stored(request.getSession(), name));
        }

        assertEquals(
                Collections.singletonList(Locale.FRENCH),
                manager.getUserInstance(next).getLocaleManager().getSessionLocales());
    }

    private static Object stored(HttpSession session, String name) {
        return SerializationUtils.clone((Serializable) session.getAttribute(name));
    }
}
