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
package org.apereo.portal.adminpages.groupsmanager;

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.apereo.portal.adminpages.groupsmanager.GroupsManagerTestSupport.EVERYONE;
import static org.apereo.portal.adminpages.groupsmanager.GroupsManagerTestSupport.URL;
import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupDefinition;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupTestGroupDefinition;
import org.jsoup.nodes.Document;
import org.junit.Before;
import org.junit.Test;

public class CustomGroupControllerTest {

    private static final String CUSTOM = URL + "/custom-group";
    private static final String FROM = "select/01234567-89ab-cdef-0123-456789abcdef";

    private GroupsManagerTestSupport groups;

    @Before
    public void setUp() throws Exception {
        groups = new GroupsManagerTestSupport();
    }

    private String startWithName(String name) throws Exception {
        return groups.post(
                post(CUSTOM).param("parent", EVERYONE).param("from", FROM).param("name", name));
    }

    @Test
    public void leadsFromTheSelectorToTheReview() throws Exception {
        final String select = groups.start(get(URL + "/select").param("type", "group"));
        final Document selector = groups.show(select);
        assertEquals(
                CUSTOM + "?parent=local.0&from=select/" + select.replaceAll(".*/", ""),
                selector.select("a[href*=custom-group]").attr("href").replace("%2F", "/"));

        final String include = startWithName("Staff only");
        groups.post(post(include).param("add", "group:local.14"));
        final String exclude = groups.post(post(include).param("next", ""));
        groups.post(post(exclude).param("add", "group:local.0"));
        final Document review = groups.show(groups.post(post(exclude).param("next", "")));

        assertEquals("Staff only", review.select("#name").val());
        assertEquals(
                "People who are in all of these groups: Staff <b>. They are in none of these:"
                        + " Everyone",
                review.select("form > p").text());
    }

    @Test
    public void needsAtLeastOneGroup() throws Exception {
        final String include = startWithName("Nobody");
        final String exclude = groups.post(post(include).param("next", ""));
        final String review = groups.post(post(exclude).param("next", ""));

        assertEquals(
                "Choose at least one group to include or to exclude.",
                groups.show(review).select("[role=alert]").text());
        assertEquals(review, groups.post(post(review).param("name", "Nobody")));
        verifyNoInteractions(groups.pagsService);
    }

    @Test
    public void refusesANameThatPagsRefuses() throws Exception {
        for (final String name : List.of("four", "a/bcdef", "     ")) {
            final Document page =
                    groups.mvc.content(
                            groups.mvc
                                    .performWithCsrf(
                                            ADMIN,
                                            post(CUSTOM)
                                                    .param("parent", EVERYONE)
                                                    .param("from", FROM)
                                                    .param("name", name))
                                    .andExpect(status().isOk())
                                    .andReturn());
            assertEquals(
                    "The name needs 5 to 500 characters and can't have / or \\",
                    page.select("#name-error").text());
        }
    }

    @Test
    public void returnsOnlyToAStepOfThisPage() throws Exception {
        for (final String from : List.of("//example.org", "../toggle", "select/x")) {
            groups.mvc
                    .perform(ADMIN, get(CUSTOM).param("parent", EVERYONE).param("from", from))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    public void needsThePermissionToCreateInTheParent() throws Exception {
        groups.allow(true, true, true, false);

        groups.mvc
                .perform(ADMIN, get(CUSTOM).param("parent", EVERYONE).param("from", FROM))
                .andExpect(status().isForbidden());
    }

    @Test
    public void testsEachGroup() {
        final IPersonAttributesGroupTestGroupDefinition testGroup =
                CustomGroups.testGroup(
                        mock(IPersonAttributesGroupDefinition.class),
                        List.of("Staff", "Faculty"),
                        List.of("Students"));

        assertEquals(
                Set.of("group-member=Staff", "group-member=Faculty", "not-group-member=Students"),
                testGroup.getTests().stream()
                        .map(test -> test.getAttributeName() + "=" + test.getTestValue())
                        .collect(Collectors.toSet()));
    }
}
