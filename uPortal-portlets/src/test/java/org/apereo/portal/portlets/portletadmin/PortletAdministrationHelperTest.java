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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.text.ParseException;
import java.util.Date;
import org.apache.commons.lang3.time.FastDateFormat;
import org.junit.Test;

/** Unit test for PortletAdministrationHelper. */
public class PortletAdministrationHelperTest {

    @Test
    public void testIsInMaintenanceRange() {
        PortletAdministrationHelper helper = new PortletAdministrationHelper();
        FastDateFormat edf = FastDateFormat.getInstance("M/d/yyyy HH:mmZ");
        try {
            Date now = edf.parse("1/15/2022 10:30+0000");
            Date nullDate = null;
            Date beforeNow = edf.parse("1/15/2022 10:00+0000");
            Date afterNow = edf.parse("1/15/2022 11:00+0000");
            assertFalse(helper.isInMaintenanceRange(nullDate, nullDate, now));
            assertFalse(helper.isInMaintenanceRange(nullDate, beforeNow, now));
            assertFalse(helper.isInMaintenanceRange(afterNow, nullDate, now));
            assertTrue(helper.isInMaintenanceRange(beforeNow, nullDate, now));
            assertTrue(helper.isInMaintenanceRange(nullDate, afterNow, now));
        } catch (ParseException e) {
            fail("ParseException");
        }
    }
}
