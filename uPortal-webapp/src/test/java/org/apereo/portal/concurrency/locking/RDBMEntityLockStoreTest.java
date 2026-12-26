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
package org.apereo.portal.concurrency.locking;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.IBasicEntity;
import org.apereo.portal.concurrency.IEntityLock;
import org.apereo.portal.jdbc.RDBMServices;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;

/** What the store finds and deletes, on a database. */
public class RDBMEntityLockStoreTest {

    private interface Page extends IBasicEntity {}

    private interface Note extends IBasicEntity {}

    private static final Date PAST = new Date(1_000_000_000_123L);
    private static final Date NOW = new Date(1_500_000_000_000L);
    private static final Date FUTURE = new Date(2_000_000_000_456L);

    private EmbeddedDatabase database;
    private MockedStatic<RDBMServices> services;
    private MockedStatic<EntityTypesLocator> locator;
    private RDBMEntityLockStore store;

    @Before
    public void setUp() throws Exception {
        database =
                new EmbeddedDatabaseBuilder()
                        .generateUniqueName(true)
                        .setType(EmbeddedDatabaseType.HSQL)
                        .build();
        new JdbcTemplate(database)
                .execute(
                        "CREATE TABLE UP_ENTITY_LOCK (ENTITY_TYPE_ID INTEGER,"
                                + " ENTITY_KEY VARCHAR(255), LOCK_TYPE INTEGER,"
                                + " EXPIRATION_TIME TIMESTAMP, LOCK_OWNER VARCHAR(255))");
        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(Page.class)).thenReturn(1);
        when(types.getEntityIDFromType(Note.class)).thenReturn(2);
        when(types.getEntityTypeFromID(1)).thenAnswer(call -> Page.class);
        when(types.getEntityTypeFromID(2)).thenAnswer(call -> Note.class);
        locator = mockStatic(EntityTypesLocator.class);
        locator.when(EntityTypesLocator::getEntityTypes).thenReturn(types);
        services = mockStatic(RDBMServices.class);
        services.when(RDBMServices::getConnection).thenAnswer(call -> database.getConnection());

        store = new RDBMEntityLockStore();
        insert(1, "a", 0, FUTURE, "amy");
        insert(1, "b", 1, FUTURE, "O'Brien");
        insert(1, "c", 1, PAST, "amy");
        insert(2, "a", 1, PAST, "bob");
    }

    @After
    public void tearDown() {
        services.close();
        locator.close();
        database.shutdown();
    }

    private void insert(int type, String key, int lockType, Date expiration, String owner) {
        new JdbcTemplate(database)
                .update(
                        "INSERT INTO UP_ENTITY_LOCK VALUES (?, ?, ?, ?, ?)",
                        type,
                        key,
                        lockType,
                        new java.sql.Timestamp(expiration.getTime()),
                        owner);
    }

    private static List<String> describe(IEntityLock[] locks) {
        return Arrays.stream(locks)
                .map(lock -> lock.getEntityType().getSimpleName() + " " + lock.getEntityKey())
                .sorted()
                .collect(Collectors.toList());
    }

    private List<String> all() throws Exception {
        return describe(store.find(null, null, null, null, null));
    }

    @Test
    public void findsByEachCondition() throws Exception {
        assertEquals(List.of("Note a", "Page a", "Page b", "Page c"), all());
        assertEquals(List.of("Note a"), describe(store.find(Note.class, null, null, null, null)));
        assertEquals(
                List.of("Note a", "Page a"), describe(store.find(null, "a", null, null, null)));
        assertEquals(List.of("Page a"), describe(store.find(null, null, 0, null, null)));
        assertEquals(
                List.of("Note a", "Page c"), describe(store.find(null, null, null, PAST, null)));
        assertEquals(List.of("Page b"), describe(store.find(null, null, null, null, "O'Brien")));
        assertEquals(List.of("Page c"), describe(store.find(Page.class, "c", 1, PAST, "amy")));
    }

    @Test
    public void findsUnexpiredLocks() throws Exception {
        assertEquals(
                List.of("Page a", "Page b"),
                describe(store.findUnexpired(NOW, null, null, null, null)));
        assertEquals(
                List.of("Page b"),
                describe(store.findUnexpired(NOW, Page.class, "b", 1, "O'Brien")));
        assertEquals(List.of(), describe(store.findUnexpired(NOW, Note.class, null, null, null)));
    }

    @Test
    public void deletesExpiredLocks() throws Exception {
        store.deleteExpired(NOW, Page.class, "a");
        assertEquals(4, all().size());
        store.deleteExpired(NOW, Page.class, "c");
        assertEquals(List.of("Note a", "Page a", "Page b"), all());
        store.deleteExpired(NOW);
        assertEquals(List.of("Page a", "Page b"), all());
    }
}
