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
package org.apereo.portal.persondir;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.apereo.portal.utils.ReadAhead;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributeDaoFilter;
import org.apereo.services.persondir.IPersonAttributes;
import org.apereo.services.persondir.support.AbstractDefaultAttributePersonAttributeDao;
import org.apereo.services.persondir.support.NamedPersonImpl;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * The people in UP_USER. It has no attributes of theirs but the username. For the people of a
 * {@link ReadAhead} it reads the names together, and it leaves each other question to the DAO that
 * it wraps.
 *
 * @since 6.0
 */
public class UserTablePersonAttributeDao extends AbstractDefaultAttributePersonAttributeDao {

    private final IPersonAttributeDao delegate;
    private final NamedParameterJdbcOperations jdbcOperations;
    private final Set<String> usernameAttributes;

    /**
     * @param delegate reads UP_USER for one person
     * @param usernameAttributes the attributes that the delegate gives the username to
     */
    public UserTablePersonAttributeDao(
            IPersonAttributeDao delegate, DataSource dataSource, Set<String> usernameAttributes) {
        this.delegate = delegate;
        this.jdbcOperations = new NamedParameterJdbcTemplate(dataSource);
        this.usernameAttributes = usernameAttributes;
    }

    @Override
    public Set<IPersonAttributes> getPeopleWithMultivaluedAttributes(
            Map<String, List<Object>> query, IPersonAttributeDaoFilter filter) {
        final String username = getUsernameAttributeProvider().getUsernameFromQuery(query);
        if (username != null && query.size() == 1) {
            final List<String> rows = ReadAhead.find(this, username, this::readUsernames);
            if (rows != null) {
                return rows.isEmpty()
                        ? Collections.emptySet()
                        : Collections.singleton(person(username));
            }
        }
        return delegate.getPeopleWithMultivaluedAttributes(query, filter);
    }

    private Map<String, List<String>> readUsernames(List<String> usernames) {
        final Map<String, List<String>> rows = new HashMap<>();
        jdbcOperations
                .queryForList(
                        "SELECT USER_NAME FROM UP_USER WHERE USER_NAME IN (:usernames)",
                        Collections.singletonMap("usernames", usernames),
                        String.class)
                .forEach(username -> rows.put(username, Collections.singletonList(username)));
        return rows;
    }

    private IPersonAttributes person(String username) {
        final Map<String, List<Object>> attributes = new HashMap<>();
        for (final String attribute : usernameAttributes) {
            attributes.put(attribute, Collections.singletonList(username));
        }
        return new NamedPersonImpl(username, attributes);
    }

    @Override
    public Set<String> getPossibleUserAttributeNames(IPersonAttributeDaoFilter filter) {
        return delegate.getPossibleUserAttributeNames(filter);
    }

    @Override
    public Set<String> getAvailableQueryAttributes(IPersonAttributeDaoFilter filter) {
        return delegate.getAvailableQueryAttributes(filter);
    }

    @Override
    public String[] getId() {
        return delegate.getId();
    }
}
