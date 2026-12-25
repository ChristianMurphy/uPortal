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
package org.apereo.portal.groups;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A service in compositeGroupServices.xml whose classes are gone stops the groups. */
public class MissingGroupServiceClassTest {

    private static String messageFor(String attribute, String className) {
        final ComponentGroupServiceDescriptor descriptor = new ComponentGroupServiceDescriptor();
        descriptor.setName("campus");
        descriptor.setAttribute(attribute, className);
        return assertThrows(
                        GroupsException.class,
                        () ->
                                new ReferenceIndividualGroupServiceFactory()
                                        .newGroupService(descriptor))
                .getMessage();
    }

    @Test
    public void theOlderLdapStoreNamesTheSectionOfTheUpgradeGuide() {
        final String className = "org.apereo.portal.groups.ldap.LDAPGroupStoreFactory";
        final String message = messageFor("group_store_factory", className);

        assertTrue(message, message.contains(className));
        assertTrue(message, message.contains("the service 'campus' in compositeGroupServices.xml"));
        assertTrue(message, message.contains("docs/MOVE-LDAP-GROUPS.md"));
    }

    @Test
    public void anotherMissingClassNamesTheServiceAndTheFile() {
        for (final String attribute :
                new String[] {
                    "group_store_factory", "entity_store_factory", "entity_searcher_factory"
                }) {
            final String message = messageFor(attribute, "org.example.GoneFactory");

            assertTrue(message, message.contains("org.example.GoneFactory"));
            assertTrue(
                    message,
                    message.contains("the service 'campus' in compositeGroupServices.xml"));
            assertFalse(message, message.contains("MOVE-LDAP-GROUPS"));
        }
    }

    @Test
    public void anotherFailureGetsNoAdvice() {
        final String message = messageFor("group_store_factory", "java.lang.Object");

        assertFalse(message, message.contains("compositeGroupServices.xml"));
    }
}
