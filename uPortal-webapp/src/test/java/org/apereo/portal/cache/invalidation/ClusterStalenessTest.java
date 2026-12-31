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
package org.apereo.portal.cache.invalidation;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apereo.portal.cache.invalidation.ServerCluster.Member;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

/**
 * How long a server of a cluster goes on serving a value that another server has changed, also when
 * a server stalls or is busy. The servers are processes with the portal's caches and its transport,
 * on real sockets. Each test states the longest time that is allowed, and prints what it measured.
 *
 * <p>The tests know nothing about the transport, so they can judge another one. They pause
 * processes with signals and compare times of processes, which needs Linux.
 */
@EnabledOnOs(OS.LINUX)
@Timeout(240)
public class ClusterStalenessTest {

    /** The longest that a server serves an old value. The longest measured was 3.9 seconds. */
    private static final long BOUND = 10_000;

    /** Between two changes of a server: with three servers, 60 changes a second. */
    private static final long WRITE_PAUSE = 50;

    private String name;
    private ServerCluster cluster;

    @BeforeEach
    public void createDatabase(TestInfo test) throws Exception {
        name = test.getTestMethod().orElseThrow().getName();
        final Path logs = Path.of("build", "cluster-staleness", name);
        Files.createDirectories(logs);
        cluster = new ServerCluster(logs);
    }

    @AfterEach
    public void close() throws Exception {
        if (cluster != null) {
            cluster.close();
        }
    }

    @Test
    public void threeServersFollowEachOthersChanges() throws Exception {
        final long from = startThree();
        Thread.sleep(8_000);
        cluster.settleAndStop(BOUND);
        assertStaleness(from, BOUND);
    }

    private long startThree() throws Exception {
        for (int number = 0; number < 3; number++) {
            cluster.start(number, WRITE_PAUSE);
        }
        cluster.awaitJoined();
        return System.nanoTime();
    }

    /** A server stands still for a few seconds, as in a long garbage collection. */
    @Test
    public void aServerThatStoodStillShortlyCatchesUp() throws Exception {
        final long from = startThree();
        Thread.sleep(1_000);
        cluster.member(1).pause(4_000);
        Thread.sleep(10_000);
        cluster.settleAndStop(BOUND);
        assertStaleness(from, BOUND);
    }

    /** A server runs only a fifth of the time, as on a host with too little processor time. */
    @Test
    public void aSlowServerFollows() throws Exception {
        final long from = startThree();
        final Member slow = cluster.member(1);
        for (int i = 0; i < 40; i++) {
            slow.pause(200);
            Thread.sleep(50);
        }
        Thread.sleep(1_000);
        cluster.settleAndStop(BOUND);
        assertStaleness(from, BOUND);
    }

    /** An import makes many removals at once while another server is busy. */
    @Test
    public void aBurstOfRemovalsReachesABusyServer() throws Exception {
        final long from = startThree();
        cluster.member(1).command("busy 6000");
        Thread.sleep(500);
        for (int i = 0; i < 4; i++) {
            final long millis = cluster.member(0).burst(50_000);
            System.out.println("50000 removals made in " + millis + " ms");
            assertTrue(millis < 5_000, "A burst made its server wait: " + millis + " ms");
            Thread.sleep(500);
        }
        Thread.sleep(5_000);
        cluster.settleAndStop(BOUND);
        assertStaleness(from, BOUND);
    }

    private void assertStaleness(long from, long bound) {
        final List<Double> all = cluster.staleness(from);
        final String measured =
                String.format(
                        "%s: %d changes seen, median %.1f ms, 99th percentile %.1f ms, longest %.1f ms",
                        name,
                        all.size(),
                        all.get(all.size() / 2),
                        all.get(all.size() * 99 / 100),
                        all.get(all.size() - 1));
        System.out.println(measured);
        assertTrue(all.get(all.size() - 1) <= bound, measured + ", allowed " + bound);
    }
}
