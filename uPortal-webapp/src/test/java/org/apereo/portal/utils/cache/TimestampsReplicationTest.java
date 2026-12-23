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
import static org.junit.Assert.assertNotNull;

import java.time.MonthDay;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.function.IntFunction;
import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.Persistence;
import net.sf.ehcache.CacheException;
import net.sf.ehcache.CacheManager;
import net.sf.ehcache.Ehcache;
import net.sf.ehcache.Element;
import net.sf.ehcache.config.CacheConfiguration;
import net.sf.ehcache.config.Configuration;
import net.sf.ehcache.config.ConfigurationFactory;
import net.sf.ehcache.config.FactoryConfiguration;
import net.sf.ehcache.event.CacheEventListenerAdapter;
import net.sf.ehcache.util.PropertyUtil;
import org.apereo.portal.dao.portletlist.jpa.PortletList;
import org.apereo.portal.events.aggr.dao.jpa.QuarterDetailImpl;
import org.apereo.portal.security.provider.PersonImpl;
import org.hibernate.cache.ehcache.SpringBeanEhCacheRegionFactory;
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
 * <p>Two nodes, each with its own cache manager built from ehcache.xml, share one database. JGroups
 * is taken out. In its place, a listener on node A applies to node B what the replicator settings
 * of the unit's timestamps region in ehcache.xml have JGroups send: a copy of a new key when it
 * replicates puts, and a copy or a removal of a replaced value when it replicates updates. It
 * applies them at once, where JGroups sends them a moment later. Nothing else reaches node B, so
 * the timestamps have to be enough without replicated query regions.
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
    private final String timestamps;
    private final Class<?> entity;
    private final IntFunction<Object> newEntity;

    private CacheManager cacheManagerA;
    private CacheManager cacheManagerB;
    private EntityManagerFactory nodeA;
    private EntityManagerFactory nodeB;

    public TimestampsReplicationTest(
            String unit, String prefix, Class<?> entity, IntFunction<Object> newEntity) {
        this.unit = unit;
        this.prefix = prefix;
        this.timestamps =
                (prefix.isEmpty() ? "" : prefix + ".") + "default-update-timestamps-region";
        this.entity = entity;
        this.newEntity = newEntity;
    }

    @Before
    public void setUp() {
        final Map<String, String> replication = replicatorSettings(parse());
        cacheManagerA = CacheManager.newInstance(configuration("A"));
        cacheManagerB = CacheManager.newInstance(configuration("B"));
        cacheManagerA
                .getCache(timestamps)
                .getCacheEventNotificationService()
                .registerListener(new Replication(replication, cacheManagerB.getCache(timestamps)));

        final Map<String, Object> schema = new HashMap<>();
        schema.put("hibernate.hbm2ddl.auto", "create-drop");
        nodeA = boot(cacheManagerA, schema);
        nodeB = boot(cacheManagerB, new HashMap<String, Object>());
    }

    @After
    public void tearDown() {
        if (nodeB != null) {
            nodeB.close();
        }
        if (nodeA != null) {
            nodeA.close();
        }
        cacheManagerB.shutdown();
        cacheManagerA.shutdown();
    }

    @Test
    public void theOtherNodeSeesEveryChangeToATable() throws InterruptedException {
        add(nodeA, 1);
        assertEquals("Node B after the first row", 1, rows(nodeB));
        // Node B now serves its cached result
        assertEquals("Node B, from its query cache", 1, rows(nodeB));

        add(nodeA, 2);
        assertEquals(
                "Node B after node A added a second row. The timestamp of the table on node B"
                        + " is older than node B's cached result: "
                        + timestamps
                        + " in ehcache.xml must copy every update to the other nodes",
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

    private Configuration parse() {
        return ConfigurationFactory.parseConfiguration(
                getClass().getResource("/properties/ehcache.xml"));
    }

    /** ehcache.xml without its peer provider and replicators, so no JGroups channel opens. */
    private Configuration configuration(String node) {
        final Configuration configuration = parse();
        configuration.getCacheManagerPeerProviderFactoryConfiguration().clear();
        for (final CacheConfiguration cache : configuration.getCacheConfigurations().values()) {
            cache.getCacheEventListenerConfigurations()
                    .removeIf(
                            listener ->
                                    ((FactoryConfiguration<?>) listener)
                                            .getFullyQualifiedClassPath()
                                            .contains(".jgroups."));
        }
        configuration.setName("TimestampsReplicationTest." + node);
        return configuration;
    }

    /**
     * The properties of the JGroups replicator of the timestamps region, with its spaces trimmed.
     */
    private Map<String, String> replicatorSettings(Configuration configuration) {
        final CacheConfiguration cache = configuration.getCacheConfigurations().get(timestamps);
        assertNotNull(timestamps + " in ehcache.xml", cache);
        for (final Object configured : cache.getCacheEventListenerConfigurations()) {
            final FactoryConfiguration<?> listener = (FactoryConfiguration<?>) configured;
            if (!listener.getFullyQualifiedClassPath().contains(".jgroups.")) {
                continue;
            }
            final Properties properties =
                    PropertyUtil.parseProperties(
                            listener.getProperties(), listener.getPropertySeparator());
            final Map<String, String> settings = new HashMap<>();
            for (final String name : properties.stringPropertyNames()) {
                settings.put(name.trim(), properties.getProperty(name).trim());
            }
            return settings;
        }
        // No replicator: nothing reaches the other node
        return new HashMap<>();
    }

    private EntityManagerFactory boot(CacheManager cacheManager, Map<String, Object> extra) {
        final Map<String, Object> properties = new HashMap<>();
        properties.put("javax.persistence.jdbc.driver", "org.hsqldb.jdbcDriver");
        properties.put(
                "javax.persistence.jdbc.url", "jdbc:hsqldb:mem:TimestampsReplicationTest." + unit);
        properties.put("javax.persistence.jdbc.user", "sa");
        properties.put("javax.persistence.jdbc.password", "");
        properties.put(
                "hibernate.cache.region.factory_class",
                SpringBeanEhCacheRegionFactory.class.getName());
        properties.put(SpringBeanEhCacheRegionFactory.CACHE_MANAGER_NAME, cacheManager.getName());
        properties.put("hibernate.cache.region_prefix", prefix);
        properties.put("hibernate.cache.use_query_cache", "true");
        // A change first marks its tables as changing until now plus this timeout, 60 s in the
        // portal. Node B holds that mark when only the first change of a table reaches it, and its
        // results look out of date until the mark passes. One millisecond lets the test get past
        // it, as a portal does after a minute.
        properties.put("net.sf.ehcache.hibernate.cache_lock_timeout", "1");
        properties.putAll(extra);
        return Persistence.createEntityManagerFactory(unit, properties);
    }

    /**
     * What JGroupsCacheReplicator sends from node A for a change to its cache, applied to node B:
     * replicatePuts sends a copy of a new key, replicateUpdates sends a replaced value as a copy
     * (replicateUpdatesViaCopy) or as a removal, and replicateRemovals sends removals. The
     * replicator's defaults are true.
     */
    private static final class Replication extends CacheEventListenerAdapter {
        private final Map<String, String> settings;
        private final Ehcache target;

        Replication(Map<String, String> settings, Ehcache target) {
            this.settings = settings;
            this.target = target;
        }

        private boolean on(String setting) {
            return settings.isEmpty() ? false : !"false".equals(settings.get(setting));
        }

        private void copy(Element element) {
            target.put(new Element(element.getObjectKey(), element.getObjectValue()));
        }

        @Override
        public void notifyElementPut(Ehcache cache, Element element) throws CacheException {
            if (on("replicatePuts")) {
                copy(element);
            }
        }

        @Override
        public void notifyElementUpdated(Ehcache cache, Element element) throws CacheException {
            if (!on("replicateUpdates")) {
                return;
            }
            if (on("replicateUpdatesViaCopy")) {
                copy(element);
            } else {
                target.remove(element.getObjectKey());
            }
        }

        @Override
        public void notifyElementRemoved(Ehcache cache, Element element) throws CacheException {
            if (on("replicateRemovals")) {
                target.remove(element.getObjectKey());
            }
        }

        @Override
        public void notifyRemoveAll(Ehcache cache) {
            if (on("replicateRemovals")) {
                target.removeAll();
            }
        }
    }
}
