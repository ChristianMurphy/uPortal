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
package org.apereo.portal;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;

import java.util.List;
import org.apereo.portal.layout.dao.IStylesheetUserPreferencesDao;
import org.apereo.portal.persondir.ILocalAccountDao;
import org.apereo.portal.portlet.dao.IPortletEntityDao;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.PersonFactory;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;

/** UP_GROUP.GROUP_ID is a text column, so the ID of a group need not be a number. */
public class RemovalOfAUserTest {

    private static final String STUDENT = "student";
    private static final String STAFF = "staff";

    private EmbeddedDatabase dataSource;
    private JdbcTemplate jdbc;
    private RDBMUserIdentityStore identityStore;

    @Before
    public void setUp() {
        dataSource =
                new EmbeddedDatabaseBuilder()
                        .generateUniqueName(true)
                        .setType(EmbeddedDatabaseType.HSQL)
                        .build();
        jdbc = new JdbcTemplate(dataSource);
        // The column types of tables.xml
        jdbc.execute(
                "CREATE TABLE UP_ENTITY_TYPE (ENTITY_TYPE_ID INTEGER, ENTITY_TYPE_NAME VARCHAR(255))");
        jdbc.execute(
                "CREATE TABLE UP_PERMISSION (PRINCIPAL_TYPE INTEGER, PRINCIPAL_KEY VARCHAR(255))");
        jdbc.execute("CREATE TABLE UP_USER (USER_ID INTEGER, USER_NAME VARCHAR(100))");
        jdbc.execute("CREATE TABLE UP_GROUP (GROUP_ID VARCHAR(240), ENTITY_TYPE_ID INTEGER)");
        jdbc.execute(
                "CREATE TABLE UP_GROUP_MEMBERSHIP (GROUP_ID VARCHAR(200), MEMBER_KEY VARCHAR(200),"
                        + " MEMBER_IS_GROUP VARCHAR(1))");
        for (final String table :
                List.of(
                        "UP_USER_LAYOUT",
                        "UP_USER_PROFILE",
                        "UP_LAYOUT_PARAM",
                        "UP_LAYOUT_STRUCT",
                        "UP_USER_LOCALE")) {
            jdbc.execute("CREATE TABLE " + table + " (USER_ID INTEGER)");
        }
        jdbc.update("INSERT INTO UP_ENTITY_TYPE VALUES (2, ?)", IPerson.class.getName());
        jdbc.update("INSERT INTO UP_USER VALUES (7, ?)", STUDENT);
        jdbc.update("INSERT INTO UP_USER VALUES (8, ?)", STAFF);

        new PersonFactory().init();
        identityStore = new RDBMUserIdentityStore();
        identityStore.setDataSource(dataSource);
        identityStore.setPlatformTransactionManager(new DataSourceTransactionManager(dataSource));
        identityStore.setPortletEntityDao(mock(IPortletEntityDao.class));
        identityStore.setStylesheetUserPreferencesDao(mock(IStylesheetUserPreferencesDao.class));
        identityStore.setLocalAccountDao(mock(ILocalAccountDao.class));
        identityStore.setAuthorizationService(mock(IAuthorizationService.class));
    }

    @After
    public void tearDown() {
        dataSource.shutdown();
    }

    @Test
    public void leavesNoMembershipInAnOrdinaryGroup() {
        assertNoMembershipStaysIn("14");
    }

    @Test
    public void leavesNoMembershipInAGroupWhoseIdIsNotANumber() {
        assertNoMembershipStaysIn("library-staff");
    }

    @Test
    public void leavesNoMembershipInAGroupWhoseIdStartsWithZeros() {
        assertNoMembershipStaysIn("007");
    }

    @Test
    public void leavesNoMembershipInAnyOfSeveralGroups() {
        assertNoMembershipStaysIn("14", "library-staff", "007", "7");
    }

    /** MEMBER_KEY holds the names of users and the IDs of groups. */
    @Test
    public void leavesTheMembershipOfAGroupWithTheUsersNameAsId() {
        jdbc.update("INSERT INTO UP_USER VALUES (9, '14')");
        jdbc.update("INSERT INTO UP_GROUP VALUES ('20', 2)");
        jdbc.update("INSERT INTO UP_GROUP_MEMBERSHIP VALUES ('20', '14', 'F')");
        jdbc.update("INSERT INTO UP_GROUP_MEMBERSHIP VALUES ('20', '14', 'T')");

        identityStore.removePortalUID("14");

        assertEquals(
                List.of("T"),
                jdbc.queryForList("SELECT MEMBER_IS_GROUP FROM UP_GROUP_MEMBERSHIP", String.class));
    }

    private void assertNoMembershipStaysIn(String... groupIds) {
        for (final String groupId : groupIds) {
            jdbc.update("INSERT INTO UP_GROUP VALUES (?, 2)", groupId);
            for (final String user : List.of(STUDENT, STAFF)) {
                jdbc.update("INSERT INTO UP_GROUP_MEMBERSHIP VALUES (?, ?, 'F')", groupId, user);
            }
        }

        identityStore.removePortalUID(STUDENT);

        assertEquals(
                List.of(STAFF), jdbc.queryForList("SELECT USER_NAME FROM UP_USER", String.class));
        assertEquals(List.of(), groupsOf(STUDENT));
        assertEquals(List.of(groupIds), groupsOf(STAFF));
    }

    private List<String> groupsOf(String user) {
        return jdbc.queryForList(
                "SELECT GROUP_ID FROM UP_GROUP_MEMBERSHIP WHERE MEMBER_KEY = ?",
                String.class,
                user);
    }
}
