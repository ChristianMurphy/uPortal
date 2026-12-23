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
import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.Persistence;
import org.apereo.portal.cache.hibernate.InvalidatingRegionFactory;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.cache.invalidation.TwoLinkedServers;
import org.apereo.portal.events.aggr.dao.jpa.QuarterDetailImpl;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * A cached query of the aggregation unit on one node sees a change that another node made.
 *
 * <p>Hibernate keeps each table's last change time in the update timestamps region and serves a
 * cached query result only when no table it reads changed after the result was stored. A node that
 * doesn't learn of another node's change keeps serving the old result until the query region drops
 * it. The aggregation query regions with a configuration (quarters, terms, group and interval
 * settings) never expire.
 *
 * <p>Two nodes, each with the caches of cache-regions.properties ({@link TwoLinkedServers}), share
 * one database. The test delivers what node A sends to node B after each change.
 */
public class AggregationTimestampsReplicationTest {

    private static final String PREFIX = "AggrEvents";
    private static final String REGION =
            "org.apereo.portal.events.aggr.dao.jpa.QuarterDetailImpl.Query";

    private final TwoLinkedServers servers = new TwoLinkedServers();
    private EntityManagerFactory nodeA;
    private EntityManagerFactory nodeB;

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
        addQuarter(nodeA, 1);
        servers.deliver();
        assertEquals("Node B after the first quarter", 1, quarters(nodeB));
        // Node B now serves its cached result
        assertEquals("Node B, from its query cache", 1, quarters(nodeB));

        addQuarter(nodeA, 2);
        servers.deliver();
        assertEquals(
                "Node B after node A added a second quarter. The timestamp of the table on node B"
                        + " is older than node B's cached result: the timestamps region must copy"
                        + " every update to the other nodes",
                2,
                quarters(nodeB));
    }

    /** Adds a quarter in its own transaction, as an import of the aggregation settings does. */
    private static void addQuarter(EntityManagerFactory node, int quarter)
            throws InterruptedException {
        final EntityManager entityManager = node.createEntityManager();
        try {
            entityManager.getTransaction().begin();
            entityManager.persist(
                    new QuarterDetailImpl(
                            MonthDay.of(quarter, 1), MonthDay.of(quarter, 2), quarter));
            entityManager.getTransaction().commit();
        } finally {
            entityManager.close();
        }
        // Hibernate's timestamps count milliseconds. A result cached in the same one could look
        // older than the change.
        Thread.sleep(5);
    }

    /** The number of quarters, read with the hints of BaseJpaDao.createCachedQuery. */
    private static int quarters(EntityManagerFactory node) throws InterruptedException {
        final EntityManager entityManager = node.createEntityManager();
        try {
            return entityManager
                    .createQuery("select q from QuarterDetailImpl q")
                    .setHint("org.hibernate.cacheable", true)
                    .setHint("org.hibernate.cacheRegion", REGION)
                    .getResultList()
                    .size();
        } finally {
            entityManager.close();
            Thread.sleep(5);
        }
    }

    private static EntityManagerFactory boot(
            InvalidatingCacheManager cacheManager, Map<String, Object> extra) {
        final Map<String, Object> properties = new HashMap<>();
        properties.put("javax.persistence.jdbc.driver", "org.hsqldb.jdbcDriver");
        properties.put(
                "javax.persistence.jdbc.url",
                "jdbc:hsqldb:mem:AggregationTimestampsReplicationTest");
        properties.put("javax.persistence.jdbc.user", "sa");
        properties.put("javax.persistence.jdbc.password", "");
        properties.put(
                "hibernate.cache.region.factory_class",
                new InvalidatingRegionFactory(cacheManager));
        properties.put("hibernate.cache.region_prefix", PREFIX);
        properties.put("hibernate.cache.use_query_cache", "true");
        properties.putAll(extra);
        return Persistence.createEntityManagerFactory("AggrEventsDb", properties);
    }
}
