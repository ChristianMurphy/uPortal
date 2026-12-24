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
package org.apereo.portal.persondir.support;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.apereo.portal.utils.SourceFailures;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributes;
import org.apereo.services.persondir.support.NamedPersonImpl;
import org.apereo.services.persondir.support.SimpleUsernameAttributeProvider;
import org.junit.Before;
import org.junit.Test;

public class FailureNotingMergingPersonAttributeDaoTest {

    private final IPersonAttributeDao ldap = mock(IPersonAttributeDao.class);
    private final IPersonAttributeDao local = mock(IPersonAttributeDao.class);
    private final FailureNotingMergingPersonAttributeDao dao =
            new FailureNotingMergingPersonAttributeDao();

    @Before
    public void setUp() {
        dao.setUsernameAttributeProvider(new SimpleUsernameAttributeProvider("username"));
        dao.setPersonAttributeDaos(Arrays.asList(ldap, local));
        final Map<IPersonAttributeDao, String> names = new IdentityHashMap<>();
        names.put(ldap, "campusLdap");
        dao.setSourceNames(names);
        final Map<String, List<Object>> attributes =
                Collections.singletonMap("mail", Collections.singletonList("zoe@example.org"));
        when(local.getPeopleWithMultivaluedAttributes(any(), any()))
                .thenReturn(Collections.singleton(new NamedPersonImpl("zoe", attributes)));
    }

    @Test
    public void aFailedSourceIsLeftOutAndNoted() {
        when(ldap.getPeopleWithMultivaluedAttributes(any(), any()))
                .thenThrow(new IllegalStateException("Connection refused"));

        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            final IPersonAttributes zoe = dao.getPerson("zoe", null);

            assertEquals("zoe@example.org", zoe.getAttributeValue("mail"));
            assertEquals(Collections.singleton("campusLdap"), failures.getSources());
        }
    }

    @Test
    public void aSourceThatDoesNotKnowThePersonIsNoFailure() {
        when(ldap.getPeopleWithMultivaluedAttributes(any(), any())).thenReturn(null);
        when(local.getPeopleWithMultivaluedAttributes(any(), any())).thenReturn(null);

        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertNull(dao.getPerson("zoe", null));
            assertTrue(failures.isEmpty());
        }
    }
}
