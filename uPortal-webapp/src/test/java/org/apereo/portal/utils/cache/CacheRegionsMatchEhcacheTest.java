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

import java.io.InputStream;
import java.time.Duration;
import java.util.Map;
import java.util.TreeMap;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.cache.invalidation.ReplicationMode;
import org.apereo.portal.cache.invalidation.TwoLinkedServers;
import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * cache-regions.properties has the caches of ehcache.xml, each with the same size, time to live,
 * time to idle, replication, tags and health report. The two differences are named here. The file
 * is read as plain XML, without Ehcache.
 */
public class CacheRegionsMatchEhcacheTest {

    private static final String CAS_TICKETS =
            "org.jasig.cas.client.proxy.EhcacheBackedProxyGrantingTicketStorageImpl.cache";
    private static final String PORTAL_TIMESTAMPS = "default-update-timestamps-region";

    @Test
    public void everyCacheHasTheSettingsOfEhcacheXml() throws Exception {
        final Map<String, String> expected = new TreeMap<>();
        final NodeList caches = ehcacheXml().getElementsByTagName("cache");
        for (int i = 0; i < caches.getLength(); i++) {
            final Element cache = (Element) caches.item(i);
            assertEquals("false", cache.getAttribute("overflowToDisk"));
            assertEquals("false", cache.getAttribute("diskPersistent"));
            expected.put(cache.getAttribute("name"), describe(cache));
        }

        // The CAS client's own Ehcache storage class was the only user of this cache
        expected.remove(CAS_TICKETS);
        // Another server could keep an outdated query result, as with AggrEvents (MOD-I562)
        expected.compute(
                PORTAL_TIMESTAMPS,
                (name, settings) -> settings.replace("mode=LOCAL", "mode=COPY"));

        final Map<String, String> actual = new TreeMap<>();
        final InvalidatingCacheManager regions = TwoLinkedServers.singleServer();
        for (String name : regions.getCacheNames()) {
            actual.put(name, describe(regions.getCache(name).getRegion()));
        }
        assertEquals(join(expected), join(actual));
    }

    private static Element ehcacheXml() throws Exception {
        try (InputStream in =
                CacheRegionsMatchEhcacheTest.class.getResourceAsStream(
                        "/properties/ehcache.xml")) {
            return DocumentBuilderFactory.newInstance()
                    .newDocumentBuilder()
                    .parse(in)
                    .getDocumentElement();
        }
    }

    private static String join(Map<String, String> settings) {
        final StringBuilder lines = new StringBuilder();
        settings.forEach((name, line) -> lines.append(name).append(' ').append(line).append('\n'));
        return lines.toString();
    }

    private static String describe(CacheRegion region) {
        return describe(
                region.getMaximumSize() == CacheRegion.UNBOUNDED ? 0 : region.getMaximumSize(),
                seconds(region.getTimeToLive()),
                seconds(region.getTimeToIdle()),
                region.getReplication(),
                region.getTagger() != null,
                region.getEvictionListener() != null);
    }

    private static long seconds(Duration duration) {
        return duration == null ? 0 : duration.getSeconds();
    }

    private static String describe(Element cache) {
        final boolean eternal = Boolean.parseBoolean(cache.getAttribute("eternal"));
        ReplicationMode mode = ReplicationMode.LOCAL;
        // PAGS searched for a person's memberships. The tags do that now
        boolean tagged = cache.getElementsByTagName("searchable").getLength() > 0;
        boolean reported = false;
        final NodeList listeners = cache.getElementsByTagName("cacheEventListenerFactory");
        for (int i = 0; i < listeners.getLength(); i++) {
            final Map<String, String> properties = new TreeMap<>();
            for (String property :
                    ((Element) listeners.item(i)).getAttribute("properties").split(",")) {
                final String[] parts = property.trim().split("=");
                properties.put(parts[0].trim(), parts[1].trim());
            }
            final String bean = properties.get("beanName");
            if (bean == null) {
                mode = mode(properties);
            } else if (bean.equals("tagTrackingCacheEventListener")) {
                tagged = true;
            } else if (bean.equals("insufficientSizeCacheEventListener")) {
                reported = true;
            } else {
                throw new AssertionError(bean);
            }
        }
        return describe(
                Long.parseLong(cache.getAttribute("maxElementsInMemory")),
                eternal ? 0 : Long.parseLong(cache.getAttribute("timeToLiveSeconds")),
                eternal ? 0 : Long.parseLong(cache.getAttribute("timeToIdleSeconds")),
                mode,
                tagged,
                reported);
    }

    private static ReplicationMode mode(Map<String, String> replicator) {
        final String events =
                replicator.get("replicatePuts")
                        + " "
                        + replicator.get("replicateUpdates")
                        + " "
                        + replicator.get("replicateUpdatesViaCopy")
                        + " "
                        + replicator.get("replicateRemovals");
        switch (events) {
            case "false true false true":
                return ReplicationMode.INVALIDATE;
            case "false false null true":
                return ReplicationMode.REMOVALS;
            case "true true true true":
                return ReplicationMode.COPY;
            default:
                throw new AssertionError(events);
        }
    }

    private static String describe(
            long size,
            long timeToLive,
            long timeToIdle,
            ReplicationMode mode,
            boolean tagged,
            boolean reported) {
        return String.format(
                "size=%d ttl=%d tti=%d mode=%s tagged=%s reported=%s",
                size, timeToLive, timeToIdle, mode, tagged, reported);
    }
}
