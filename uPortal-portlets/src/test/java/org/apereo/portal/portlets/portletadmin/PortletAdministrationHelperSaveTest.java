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
package org.apereo.portal.portlets.portletadmin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import javax.portlet.PortletRequest;
import org.apache.pluto.container.driver.PortalDriverContainerServices;
import org.apache.pluto.container.driver.PortletRegistryService;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.io.xml.portlet.IPortletPublishingService;
import org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl;
import org.apereo.portal.portlet.dao.jpa.PortletTypeImpl;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletLifecycleEntry;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlet.registry.IPortletCategoryRegistry;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlet.registry.IPortletTypeRegistry;
import org.apereo.portal.portletpublishing.xml.PortletPublishingDefinition;
import org.apereo.portal.portlets.Attribute;
import org.apereo.portal.portlets.portletadmin.xmlsupport.IChannelPublishingDefinitionDao;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionManager;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IUpdatingPermissionManager;
import org.junit.Before;
import org.junit.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** What {@link PortletAdministrationHelper#savePortletRegistration} does to the definition. */
public class PortletAdministrationHelperSaveTest {

    private final PortletAdministrationHelper helper = new PortletAdministrationHelper();
    private final IPerson admin = mock(IPerson.class);
    private PortletDefinitionImpl definition;

    @Before
    public void setUp() {
        final IPortletType type = new PortletTypeImpl("Portlet", "portlet.cpd.xml");
        definition =
                new PortletDefinitionImpl(type, "news", "News", "News", "/news", "news", false) {
                    @Override
                    public IPortletDefinitionId getPortletDefinitionId() {
                        final IPortletDefinitionId id = mock(IPortletDefinitionId.class);
                        when(id.getStringId()).thenReturn("12");
                        return id;
                    }
                };
        when(admin.getEntityIdentifier()).thenReturn(new EntityIdentifier("admin", IPerson.class));

        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        when(principal.hasPermission(
                        eq(IPermission.PORTAL_PUBLISH),
                        anyString(),
                        eq(IPermission.ALL_PORTLETS_TARGET)))
                .thenReturn(true);
        final IPermissionManager permissions = mock(IPermissionManager.class);
        when(permissions.getAuthorizedPrincipals(anyString(), anyString()))
                .thenReturn(new IAuthorizationPrincipal[0]);
        final IAuthorizationService authorizationService = mock(IAuthorizationService.class);
        when(authorizationService.newPrincipal("admin", IPerson.class)).thenReturn(principal);
        when(authorizationService.newPermissionManager(anyString())).thenReturn(permissions);
        when(authorizationService.newUpdatingPermissionManager(anyString()))
                .thenReturn(mock(IUpdatingPermissionManager.class));

        final IPortletDefinitionRegistry definitions = mock(IPortletDefinitionRegistry.class);
        when(definitions.getPortletDefinition("12")).thenReturn(definition);
        final IPortletCategoryRegistry categories = mock(IPortletCategoryRegistry.class);
        when(categories.getParentCategories(any(PortletDefinitionImpl.class)))
                .thenReturn(Collections.emptySet());
        final IPortletTypeRegistry types = mock(IPortletTypeRegistry.class);
        when(types.getPortletType(type.getId())).thenReturn(type);

        ReflectionTestUtils.setField(helper, "authorizationService", authorizationService);
        ReflectionTestUtils.setField(helper, "portletDefinitionRegistry", definitions);
        ReflectionTestUtils.setField(helper, "portletCategoryRegistry", categories);
        ReflectionTestUtils.setField(helper, "portletTypeRegistry", types);
        ReflectionTestUtils.setField(
                helper, "portletPublishingService", mock(IPortletPublishingService.class));
        setState(PortletLifecycleState.PUBLISHED);
    }

    private void setState(PortletLifecycleState state) {
        definition.clearLifecycle();
        definition.updateLifecycleState(
                state, admin, new Date(System.currentTimeMillis() - 60_000));
    }

    /** The state that the save gave the portlet. It counts from the next millisecond on. */
    private PortletLifecycleState lastState() {
        final List<IPortletLifecycleEntry> entries = definition.getLifecycle();
        return entries.get(entries.size() - 1).getLifecycleState();
    }

    private PortletDefinitionForm form() {
        final PortletDefinitionForm form = new PortletDefinitionForm(definition);
        form.setLifecycleState(PortletLifecycleState.PUBLISHED);
        return form;
    }

    @Test
    public void removesAParameterThatWasCleared() {
        definition.addParameter("iconUrl", "/icon.png");
        definition.addParameter("quicklink", "3");
        final PortletDefinitionForm form = form();
        form.getParameters().put("iconUrl", new Attribute(""));

        helper.savePortletRegistration(admin, form);

        assertNull(definition.getParameter("iconUrl"));
        assertEquals("3", definition.getParameter("quicklink").getValue());
    }

    @Test
    public void removesAParameterThatWasClearedInTheFlow() {
        definition.addParameter("iconUrl", "/icon.png");
        final PortletDefinitionForm form = form();
        form.getParameters().put("iconUrl", new Attribute(""));
        final IChannelPublishingDefinitionDao types = mock(IChannelPublishingDefinitionDao.class);
        when(types.getChannelPublishingDefinition(form.getTypeId()))
                .thenReturn(new PortletPublishingDefinition());
        ReflectionTestUtils.setField(helper, "portletPublishingDefinitionDao", types);
        final PortalDriverContainerServices container = mock(PortalDriverContainerServices.class);
        when(container.getPortletRegistryService()).thenReturn(mock(PortletRegistryService.class));
        ReflectionTestUtils.setField(helper, "portalDriverContainerServices", container);
        final Map<String, String[]> parameters =
                Collections.singletonMap("parameters['iconUrl'].value", new String[] {""});
        final PortletRequest request = mock(PortletRequest.class);
        when(request.getParameterMap()).thenReturn(parameters);
        when(request.getParameterNames()).thenReturn(Collections.enumeration(parameters.keySet()));

        helper.cleanOptions(form, request);
        helper.savePortletRegistration(admin, form);

        assertNull(definition.getParameter("iconUrl"));
    }

    private PortletLifecycleState saveMaintenance(String stopDate, String restartDate) {
        setState(PortletLifecycleState.CREATED);
        final PortletDefinitionForm form = form();
        form.setLifecycleState(PortletLifecycleState.MAINTENANCE);
        form.setStopImmediately(stopDate == null);
        form.setStopDate(stopDate);
        form.setStopTime("00:00");
        form.setRestartManually(restartDate == null);
        form.setRestartDate(restartDate);
        form.setRestartTime("00:00");
        helper.savePortletRegistration(admin, form);
        return lastState();
    }

    @Test
    public void publishesAPortletUntilItsMaintenanceStarts() {
        assertEquals(PortletLifecycleState.PUBLISHED, saveMaintenance("1/2/2199", null));
        assertEquals(PortletLifecycleState.PUBLISHED, saveMaintenance("1/2/2199", "1/3/2199"));
        assertEquals(PortletLifecycleState.MAINTENANCE, saveMaintenance(null, "1/3/2199"));
        assertEquals(PortletLifecycleState.MAINTENANCE, saveMaintenance(null, null));
    }

    @Test
    public void takesAPortletOutOfServiceWhenItsMaintenanceHasStarted() {
        final PortletDefinitionForm form = form();
        form.setStopImmediately(false);
        form.setStopDate("1/2/2001");
        form.setStopTime("00:00");
        form.setRestartManually(true);

        helper.savePortletRegistration(admin, form);

        assertEquals(PortletLifecycleState.MAINTENANCE, lastState());
    }

    @Test
    public void savesAndRemovesAPortletWithoutALifecycle() {
        definition.clearLifecycle();

        helper.removePortletRegistration(admin, new PortletDefinitionForm(definition));
        helper.savePortletRegistration(admin, form());

        assertEquals(PortletLifecycleState.PUBLISHED, lastState());
    }
}
