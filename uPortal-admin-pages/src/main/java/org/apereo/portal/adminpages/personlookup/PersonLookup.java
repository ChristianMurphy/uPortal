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
package org.apereo.portal.adminpages.personlookup;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.portlet.PortletPreferences;
import org.apache.commons.lang3.StringUtils;
import org.apereo.portal.portlets.lookup.IPersonLookupHelper;
import org.apereo.portal.security.IPerson;
import org.apereo.services.persondir.IPersonAttributes;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

/**
 * The search for a person. A page that uses it shows the search at {@code <page>/person}. The link
 * of a result leads back to the page itself, with the user name in the parameter {@code person}.
 *
 * <p>The results hold only the people and the attributes that the searcher may see. The page has to
 * ask {@link #find} for the person whose name it gets, which checks this again.
 */
@Component
public class PersonLookup {

    private final IPersonLookupHelper helper;

    public PersonLookup(IPersonLookupHelper helper) {
        this.helper = helper;
    }

    /**
     * Shows the search form and, once there are terms, the people found.
     *
     * @param attribute the attribute to search in, or {@code null} or an unknown one for all
     * @return the name of the template
     */
    public String show(
            PortletPreferences preferences,
            IPerson searcher,
            @Nullable String attribute,
            @Nullable String terms,
            Model model) {
        final Set<String> attributes = helper.getQueryAttributes(preferences);
        model.addAttribute("attributes", attributes);
        model.addAttribute("attribute", attribute);
        model.addAttribute("terms", terms);
        if (StringUtils.isNotBlank(terms)) {
            final Map<String, Object> query = new HashMap<>();
            for (final String name :
                    attribute != null && attributes.contains(attribute)
                            ? Set.of(attribute)
                            : attributes) {
                query.put(name, terms);
            }
            model.addAttribute("people", search(searcher, query));
        }
        return "person-lookup/show";
    }

    /**
     * The person with this user name, or {@code null} when the searcher can't see such a person.
     */
    public @Nullable IPersonAttributes find(IPerson searcher, @Nullable String username) {
        return StringUtils.isNotBlank(username) ? helper.findPerson(searcher, username) : null;
    }

    private List<FoundPerson> search(IPerson searcher, Map<String, Object> query) {
        final List<FoundPerson> result = new ArrayList<>();
        final List<IPersonAttributes> people;
        try {
            people = helper.searchForPeople(searcher, query);
        } catch (IllegalArgumentException e) {
            // The searcher may not see any of the attributes in the query
            return result;
        }
        for (final IPersonAttributes person : people) {
            final Object displayName = person.getAttributeValue("displayName");
            result.add(
                    new FoundPerson(
                            person.getName(),
                            displayName != null ? displayName.toString() : person.getName()));
        }
        return result;
    }

    /** A line of the results. */
    public static final class FoundPerson {
        private final String username;
        private final String displayName;

        private FoundPerson(String username, String displayName) {
            this.username = username;
            this.displayName = displayName;
        }

        public String getUsername() {
            return username;
        }

        public String getDisplayName() {
            return displayName;
        }
    }
}
