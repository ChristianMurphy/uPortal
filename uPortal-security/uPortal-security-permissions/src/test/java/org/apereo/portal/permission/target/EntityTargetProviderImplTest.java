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
package org.apereo.portal.permission.target;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.LinkedHashSet;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.junit.Test;

public class EntityTargetProviderImplTest {

    private final IGroupListHelper groupListHelper = mock(IGroupListHelper.class);

    private void entity(String type, String key, String name) {
        final JsonEntityBean entity = new JsonEntityBean();
        entity.setEntityType(type);
        entity.setId(key);
        entity.setName(name);
        when(groupListHelper.getEntity(eq(type), eq(key), anyBoolean())).thenReturn(entity);
    }

    /** The lookup of a person answers for any key, and says nothing about whether they exist. */
    @Test
    public void prefersTheTypeThatReallyHasTheKey() {
        when(groupListHelper.getEntity(eq("person"), anyString(), anyBoolean()))
                .thenAnswer(
                        call -> {
                            final JsonEntityBean person = new JsonEntityBean();
                            person.setEntityType("person");
                            person.setId(call.getArgument(1));
                            person.setName(call.getArgument(1));
                            return person;
                        });
        entity("group", "local.35", "Faculty");
        entity("portlet", "PORTLET_ID.7", "Snooper");
        final EntityTargetProviderImpl provider =
                new EntityTargetProviderImpl(
                        new LinkedHashSet<>(
                                Arrays.asList("person", "portlet", "category", "group")));
        provider.setGroupListHelper(groupListHelper);

        assertEquals("Faculty", provider.getTarget("local.35").getName());
        assertEquals("Snooper", provider.getTarget("PORTLET_ID.7").getName());
        assertEquals(
                IPermissionTarget.TargetType.PERSON, provider.getTarget("amy").getTargetType());
    }
}
