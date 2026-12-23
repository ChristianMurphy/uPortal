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
package org.apereo.portal.utils.cache;

import static org.junit.Assert.assertEquals;

import java.time.MonthDay;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntFunction;
import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.Persistence;
import org.apereo.portal.cache.hibernate.InvalidatingRegionFactory;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.cache.invalidation.TwoLinkedServers;
import org.apereo.portal.dao.portletlist.jpa.PortletList;
import org.apereo.portal.events.aggr.dao.jpa.QuarterDetailImpl;
import org.apereo.portal.security.provider.PersonImpl;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * A cached query on one node sees a change that another node made, in each persistence unit with a
 * second-level cache.
 *
 * <p>Hibernate keeps each table's last change time in the update timestamps region and serves a
 * cached query result only when no table it reads changed after the result was stored. A node that
 * doesn't learn of another node's change keeps serving the old result until the query region drops
 * it. The aggregation query regions with a configuration (quarters, terms, group and interval
 * settings) never expire, and the one for portlet definitions keeps a result for six hours.
 *
 * <p>Two nodes, each with the caches of cache-regions.properties ({@link TwoLinkedServers}), share
 * one database. The test delivers what node A sends to node B after each change. The query regions
 * are local, so the timestamps have to be enough.
 */
@RunWith(Parameterized.class)
public class TimestampsReplicationTest {

    @Parameters(name = "{0}")
    public static Object[][] units() {
        return new Object[][] {
            {
                "PortalDb",
                "",
                PortletList.class,
                (IntFunction<Object>) TimestampsReplicationTest::portletList
            },
            {
                "AggrEventsDb",
                "AggrEvents",
                QuarterDetailImpl.class,
                (IntFunction<Object>)
                        i -> new QuarterDetailImpl(MonthDay.of(i, 1), MonthDay.of(i, 2), i)
            },
        };
    }

    private final String unit;
    private final String prefix;
    private final Class<?> entity;
    private final IntFunction<Object> newEntity;

    private final TwoLinkedServers servers = new TwoLinkedServers();
    private EntityManagerFactory nodeA;
    private EntityManagerFactory nodeB;

    public TimestampsReplicationTest(
            String unit, String prefix, Class<?> entity, IntFunction<Object> newEntity) {
        this.unit = unit;
        this.prefix = prefix;
        this.entity = entity;
        this.newEntity = newEntity;
    }

    @Before
    public void setUp() {
        final Map<String, Object> schema = new HashMap<>();
        schema.put("hibernate.hbm2ddl.auto", "create-drop");
        nodeA = boot(servers.a(), schema);
        nodeB = boot(servers.b(), new HashMap<String, Object>());
    }

    @After
    public void tearDown() {
        if (nodeB != null) {
            nodeB.close();
        }
        if (nodeA != null) {
            nodeA.close();
        }
        servers.close();
    }

    @Test
    public void theOtherNodeSeesEveryChangeToATable() throws InterruptedException {
        add(nodeA, 1);
        servers.deliver();
        assertEquals("Node B after the first quarter", 1, rows(nodeB));
        // Node B now serves its cached result
        assertEquals("Node B, from its query cache", 1, rows(nodeB));

        add(nodeA, 2);
        servers.deliver();
        assertEquals(
                "Node B after node A added a second quarter. The timestamp of the table on node B"
                        + " is older than node B's cached result: the timestamps region must copy"
                        + " every update to the other nodes",
                2,
                rows(nodeB));
    }

    private static PortletList portletList(int number) {
        final PersonImpl owner = new PersonImpl();
        owner.setUserName("owner");
        final PortletList list = new PortletList();
        list.setOwnerUsername("owner");
        list.setName("List" + number);
        list.prepareForPersistence(owner);
        return list;
    }

    /** Adds a row in its own transaction. */
    private void add(EntityManagerFactory node, int number) throws InterruptedException {
        final EntityManager entityManager = node.createEntityManager();
        try {
            entityManager.getTransaction().begin();
            entityManager.persist(newEntity.apply(number));
            entityManager.getTransaction().commit();
        } finally {
            entityManager.close();
        }
        // Hibernate's timestamps count milliseconds. A result cached in the same one could look
        // older than the change.
        Thread.sleep(5);
    }

    /** The number of rows, read with the hints of BaseJpaDao.createCachedQuery. */
    private int rows(EntityManagerFactory node) throws InterruptedException {
        final EntityManager entityManager = node.createEntityManager();
        try {
            return entityManager
                    .createQuery("select e from " + entity.getSimpleName() + " e")
                    .setHint("org.hibernate.cacheable", true)
                    .setHint("org.hibernate.cacheRegion", entity.getName() + ".Query")
                    .getResultList()
                    .size();
        } finally {
            entityManager.close();
            Thread.sleep(5);
        }
    }

    private EntityManagerFactory boot(
            InvalidatingCacheManager cacheManager, Map<String, Object> extra) {
        final Map<String, Object> properties = new HashMap<>();
        properties.put("javax.persistence.jdbc.driver", "org.hsqldb.jdbcDriver");
        properties.put(
                "javax.persistence.jdbc.url", "jdbc:hsqldb:mem:TimestampsReplicationTest." + unit);
        properties.put("javax.persistence.jdbc.user", "sa");
        properties.put("javax.persistence.jdbc.password", "");
        properties.put(
                "hibernate.cache.region.factory_class",
                new InvalidatingRegionFactory(cacheManager));
        properties.put("hibernate.cache.region_prefix", prefix);
        properties.put("hibernate.cache.use_query_cache", "true");
        properties.putAll(extra);
        return Persistence.createEntityManagerFactory(unit, properties);
    }
}
