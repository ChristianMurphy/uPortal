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
package org.apereo.portal.adminpages;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlet.rendering.adminpage.AdminPageRegistry;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.junit.Before;
import org.junit.Test;

public class AdminPageAccessTest {

    private static final String PAGE = "demo-page";

    private final AdminPageRegistry registry = mock(AdminPageRegistry.class);
    private final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
    private final IPerson person = mock(IPerson.class);
    private final IPortletDefinition other = definition("1", "other", null);
    private final IPortletDefinition copy = definition("2", "copy", PAGE);
    private final IPortletDefinition original = definition("3", PAGE, PAGE);
    private AdminPageAccess access;

    @Before
    public void setUp() {
        when(person.getEntityIdentifier()).thenReturn(new EntityIdentifier("amy", IPerson.class));
        final IAuthorizationService authorizationService = mock(IAuthorizationService.class);
        when(authorizationService.newPrincipal("amy", IPerson.class)).thenReturn(principal);
        final IPortletDefinitionRegistry definitions = mock(IPortletDefinitionRegistry.class);
        when(definitions.getAllPortletDefinitions()).thenReturn(List.of(other, copy, original));
        access = new AdminPageAccess(registry, definitions, authorizationService);
    }

    private IPortletDefinition definition(String id, String fname, String page) {
        final IPortletDefinitionId definitionId = mock(IPortletDefinitionId.class);
        when(definitionId.getStringId()).thenReturn(id);
        final IPortletDefinition definition = mock(IPortletDefinition.class);
        when(definition.getPortletDefinitionId()).thenReturn(definitionId);
        when(definition.getFName()).thenReturn(fname);
        when(registry.getPage(definition)).thenReturn(page);
        return definition;
    }

    @Test
    public void refusesAPersonWhoMaySeeOnlyOtherPortlets() {
        when(principal.canRender("1")).thenReturn(true);

        assertNull(access.findDefinition(PAGE, person));
    }

    @Test
    public void acceptsAnyDefinitionThatThePersonMaySee() {
        when(principal.canRender("2")).thenReturn(true);

        assertSame(copy, access.findDefinition(PAGE, person));
    }

    @Test
    public void prefersTheDefinitionWithThePagesOwnFname() {
        when(principal.canRender("2")).thenReturn(true);
        when(principal.canRender("3")).thenReturn(true);

        assertSame(original, access.findDefinition(PAGE, person));
    }

    @Test
    public void refusesAControllerThatIsNotAPage() {
        when(principal.canRender("1")).thenReturn(true);
        when(principal.canRender("3")).thenReturn(true);

        assertNull(access.findDefinition("", person));
        assertNull(access.findDefinition("{page}", person));
    }
}
