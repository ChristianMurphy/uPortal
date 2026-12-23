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
package org.apereo.portal.adminpages.portaladministration;

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.apereo.portal.adminpages.AdminPagesMvc.GUEST;
import static org.apereo.portal.adminpages.AdminPagesMvc.LOGIN_URL;
import static org.apereo.portal.adminpages.AdminPagesMvc.STUDENT;
import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Locale;
import javax.portlet.PortletPreferences;
import org.apereo.portal.adminpages.AdminPagesMvc;
import org.jsoup.nodes.Document;
import org.junit.Before;
import org.junit.Test;

public class PortalAdministrationControllerTest {

    private static final String URL = "/uPortal/admin/portal-administration";
    private static final String SKIN = PortalAdministrationController.SKIN_FNAME;
    private static final String SKIN_SETTINGS =
            "a[href=/uPortal/p/" + SKIN + "/max/render.uP?pCm=config]";

    private AdminPagesMvc mvc;

    @Before
    public void setUp() throws Exception {
        mvc = new AdminPagesMvc("portal-administration");
    }

    @Test
    public void linksToTheTools() throws Exception {
        final Document page = show();

        assertEquals(
                List.of("Portal Entity Administration", "Portal Administration", "Import/Export"),
                page.select("h3").eachText());
        assertEquals(
                List.of(
                        "/uPortal/p/user-administration",
                        "/uPortal/p/portlet-admin",
                        "/uPortal/p/groupsmanager",
                        "/uPortal/p/permissionsmanager",
                        "/uPortal/p/fragment-admin",
                        "/uPortal/p/tenant-manager",
                        "/uPortal/p/cache-manager",
                        "/uPortal/p/toggle-resources-aggregation",
                        "/uPortal/p/fragment-audit",
                        "/uPortal/p/ImportExportPortlet"),
                page.select("li a").eachAttr("href"));
    }

    @Test
    public void linksToTheSkinSettingsForAUserWhoMayChangeThem() throws Exception {
        mvc.publish(SKIN, null, mock(PortletPreferences.class), ADMIN);
        assertEquals(0, show().select(SKIN_SETTINGS).size());

        mvc.permitConfigure(ADMIN, SKIN);
        assertEquals("Manage This Skin", show().select(SKIN_SETTINGS).text());
    }

    @Test
    public void rendersInTheUsersLanguage() throws Exception {
        mvc.locale(Locale.FRENCH);

        assertEquals("Gérer les utilisateurs", show().select("li a").first().text());
    }

    @Test
    public void refusesAUserWithoutThePortletsPermission() throws Exception {
        mvc.perform(STUDENT, get(URL)).andExpect(status().isForbidden());
    }

    @Test
    public void sendsAGuestToSignIn() throws Exception {
        mvc.perform(GUEST, get(URL)).andExpect(redirectedUrl(LOGIN_URL + URL));
    }

    @Test
    public void takesNoPosts() throws Exception {
        mvc.perform(ADMIN, post(URL)).andExpect(status().isForbidden());
        mvc.performWithCsrf(ADMIN, post(URL)).andExpect(status().isNotFound());
    }

    private Document show() throws Exception {
        return mvc.content(
                mvc.perform(ADMIN, get(URL))
                        .andExpect(status().isOk())
                        .andExpect(forwardedUrl(mvc.portalPage()))
                        .andReturn());
    }
}
