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
package org.apereo.portal.portlet.dao.jpa;

import static org.junit.Assert.assertEquals;

import jakarta.servlet.http.Cookie;
import org.apereo.portal.portlet.dao.IPortletCookieDao;
import org.apereo.portal.portlet.om.IPortalCookie;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.apereo.portal.test.CacheRace;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;

/**
 * The cookies of portlets can be read when the cache doesn't have them, as after a restart.
 * Hibernate puts them into the cache before it has read the portal cookie that they belong to.
 */
@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(locations = "classpath:jpaPortalCacheRaceTestContext.xml")
public class PortalCookieCacheTest extends BasePortalJpaDaoTest {

    @Autowired private IPortletCookieDao portletCookieDao;

    @Test
    public void portletCookiesAreReadFromTheDatabase() {
        final String value =
                execute(
                        () -> {
                            final IPortalCookie portalCookie =
                                    portletCookieDao.createPortalCookie(1000);
                            final Cookie cookie = new Cookie("name", "value");
                            cookie.setMaxAge(500);
                            portletCookieDao.addOrUpdatePortletCookie(portalCookie, cookie);
                            return portalCookie.getValue();
                        });
        CacheRace.evictAll(getEntityManager().getEntityManagerFactory());

        for (final String source : new String[] {"database", "cache"}) {
            final int cookies =
                    execute(
                            () ->
                                    portletCookieDao
                                            .getPortalCookie(value)
                                            .getPortletCookies()
                                            .size());
            assertEquals("Portlet cookies from the " + source, 1, cookies);
        }
    }
}
