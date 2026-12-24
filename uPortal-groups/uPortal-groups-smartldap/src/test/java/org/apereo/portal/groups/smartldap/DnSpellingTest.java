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
package org.apereo.portal.groups.smartldap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

public class DnSpellingTest {

    private static void assertSame(String one, String other) {
        assertEquals(DnSpelling.normalize(one), DnSpelling.normalize(other));
    }

    private static void assertDifferent(String one, String other) {
        assertNotEquals(DnSpelling.normalize(one), DnSpelling.normalize(other));
    }

    @Test
    public void caseSpacesEscapesAndTheOrderInAnRdnDoNotMatter() {
        assertSame("cn=Staff,ou=Groups", "CN=staff, OU=groups");
        assertSame("cn=The  Staff,ou=Groups", "cn=the staff , ou=groups");
        assertSame("cn=Smith\\, John,ou=Groups", "cn=Smith\\2c John,ou=Groups");
        assertSame("cn=J\\C3\\BCrgen,ou=Groups", "cn=J\u00fcrgen,ou=Groups");
        assertSame("cn=a+uid=b,ou=Groups", "uid=b+cn=a,ou=Groups");
    }

    @Test
    public void differentEntriesStayApart() {
        assertDifferent("cn=staff,ou=groups", "cn=staff,ou=people");
        assertDifferent("cn=staff,ou=groups", "cn=staff");
        assertDifferent("cn=staff,ou=groups", "uid=staff,ou=groups");
        // A comma in a name is no step in the tree
        assertDifferent("cn=staff\\,ou=groups", "cn=staff,ou=groups");
        assertDifferent("cn=a\\+uid=b,ou=groups", "cn=a+uid=b,ou=groups");
    }

    @Test
    public void whatIsNoDnStaysAsItIs() {
        assertEquals("Staff", DnSpelling.normalize("Staff"));
        assertEquals("uportal:apps:Staff", DnSpelling.normalize("uportal:apps:Staff"));
        assertEquals("a=b,Staff", DnSpelling.normalize("a=b,Staff"));
    }
}
