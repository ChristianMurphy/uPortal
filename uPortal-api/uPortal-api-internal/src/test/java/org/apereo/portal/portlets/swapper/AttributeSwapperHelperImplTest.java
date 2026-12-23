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
package org.apereo.portal.portlets.swapper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.security.Principal;
import java.util.List;
import java.util.Map;
import javax.portlet.PortletPreferences;
import javax.portlet.PortletRequest;
import org.apache.commons.lang.SerializationUtils;
import org.apereo.portal.persondir.PortalRootPersonAttributeDao;
import org.apereo.portal.portlets.Attribute;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.provider.PersonImpl;
import org.apereo.portal.url.IPortalRequestUtils;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.support.NamedPersonImpl;
import org.junit.Before;
import org.junit.Test;
import org.springframework.webflow.context.ExternalContext;

public class AttributeSwapperHelperImplTest {

    private final IPerson person = new PersonImpl();
    private final ExternalContext externalContext = mock(ExternalContext.class);
    private final AttributeSwapperHelperImpl helper = new AttributeSwapperHelperImpl();

    @Before
    public void setUp() {
        person.setUserName("admin");

        final Principal principal = () -> "admin";
        final PortletRequest request = mock(PortletRequest.class);
        when(request.getPreferences()).thenReturn(mock(PortletPreferences.class));
        when(externalContext.getCurrentUser()).thenReturn(principal);
        when(externalContext.getNativeRequest()).thenReturn(request);

        final IPersonAttributeDao original = mock(IPersonAttributeDao.class);
        when(original.getPerson("admin", null))
                .thenReturn(
                        new NamedPersonImpl("admin", Map.of("username", List.<Object>of("admin"))));
        final PortalRootPersonAttributeDao root = mock(PortalRootPersonAttributeDao.class);
        when(root.getDelegatePersonAttributeDao()).thenReturn(original);
        final IPersonManager personManager = mock(IPersonManager.class);
        when(personManager.getPerson(any())).thenReturn(person);

        helper.setPersonAttributeDao(root);
        helper.setPersonManager(personManager);
        helper.setPortalRequestUtils(mock(IPortalRequestUtils.class));
    }

    private void swapDepartment() {
        final AttributeSwapRequest swap = new AttributeSwapRequest();
        swap.getCurrentAttributes().put("department", new Attribute("Physics"));
        helper.swapAttributes(externalContext, swap);
    }

    /** Web Flow serializes the session's flows, and those hold the person */
    @Test
    public void personCanBeSerializedAfterASwap() {
        swapDepartment();

        final IPerson copy = (IPerson) SerializationUtils.clone(person);

        assertEquals("Physics", copy.getAttribute("department"));
    }

    @Test
    public void resetRemovesTheSwappedAttributes() {
        swapDepartment();

        helper.resetAttributes(externalContext);

        assertNull(person.getAttribute("department"));
        assertEquals("admin", person.getAttribute("username"));
    }
}
