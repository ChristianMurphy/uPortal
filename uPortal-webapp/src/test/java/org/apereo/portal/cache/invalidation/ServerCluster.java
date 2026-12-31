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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.hsqldb.server.Server;

/**
 * A cluster of {@link ClusterServer}s, each in a JVM of its own, on one database. The servers read
 * and write all the time. For each change, {@link #staleness} is how long another server still
 * served the value before it.
 */
final class ServerCluster implements AutoCloseable {

    /** Those that change again and again, and 300 for each server that change once. */
    static final int KEYS = ClusterServer.FIRST_SINGLE + 3_000;

    private static final long START_SECONDS = 60;

    private final Path logs;
    private final Server database = new Server();
    private final String url;
    private final Connection connection;
    private final List<Member> members = new ArrayList<>();

    /** When each version of a key was committed, by "key version". */
    private final Map<String, Long> committed = new ConcurrentHashMap<>();

    /**
     * What a server that crashed may have changed without sending the removal: the two keys that it
     * changed last, one of each kind, and each version that it didn't live to print.
     */
    private final Set<Integer> unsent = new HashSet<>();

    private final List<Served> served = Collections.synchronizedList(new ArrayList<>());

    ServerCluster(Path logs) throws Exception {
        this.logs = logs;
        final int port;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            port = socket.getLocalPort();
        }
        database.setSilent(true);
        database.setLogWriter(null);
        database.setAddress("127.0.0.1");
        database.setPort(port);
        database.setDatabaseName(0, "cluster");
        database.setDatabasePath(0, "mem:cluster-" + UUID.randomUUID() + ";hsqldb.tx=mvcc");
        database.start();
        url = "jdbc:hsqldb:hsql://127.0.0.1:" + port + "/cluster";
        connection = DriverManager.getConnection(url, "sa", "");
        try (Statement statement = connection.createStatement()) {
            // As in properties/db/tables.xml
            statement.execute(
                    "CREATE TABLE JGROUPSPING (own_addr VARCHAR(200) NOT NULL, cluster_name"
                            + " VARCHAR(200) NOT NULL, ping_data VARBINARY(5000), PRIMARY KEY"
                            + " (own_addr, cluster_name))");
            statement.execute("CREATE TABLE TRUTH (ID INTEGER PRIMARY KEY, VERSION BIGINT)");
            for (int key = 0; key < KEYS; key++) {
                statement.execute("INSERT INTO TRUTH VALUES (" + key + ", 1)");
            }
        }
    }

    /**
     * Starts a server without waiting for it.
     *
     * @param number 0 to 9, for the keys that it changes. No two running servers have the same.
     * @param writePause the milliseconds between two of its changes
     */
    Member start(int number, long writePause) throws IOException {
        final ProcessBuilder builder =
                new ProcessBuilder(
                        Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                        "-Xmx256m",
                        "-Djgroups.connection.url=" + url,
                        "-Djgroups.connection.username=sa",
                        "-Djgroups.connection.password=",
                        "-Djgroups.connection.driver_class=org.hsqldb.jdbc.JDBCDriver",
                        "-Dorg.apereo.portal.jgroups.auth.token=cluster-test",
                        "-DuPortal.cacheManager.jgroups.bind_addr=127.0.0.1",
                        ClusterServer.class.getName(),
                        url,
                        String.valueOf(number),
                        String.valueOf(KEYS),
                        String.valueOf(writePause));
        builder.environment().put("CLASSPATH", System.getProperty("java.class.path"));
        final File log = logs.resolve("server-" + number + "-" + members.size() + ".log").toFile();
        builder.redirectError(log);
        final Member member = new Member(number, builder.start(), log);
        members.add(member);
        return member;
    }

    /** Waits until each running server's caches are in the cluster. */
    void awaitJoined() throws Exception {
        for (Member member : members) {
            if (member.process.isAlive()) {
                member.awaitJoined();
            }
        }
    }

    /** The server that was started as the given one, from 0. */
    Member member(int index) {
        return members.get(index);
    }

    /**
     * Ends the changes, waits, and ends all servers. Each one must then have served the version of
     * every key that the database has. Without this, a removal that never arrives could go
     * unnoticed, because the next change of the same key repairs it.
     *
     * @param bound the milliseconds that the servers get for the last changes
     */
    void settleAndStop(long bound) throws Exception {
        for (Member member : members) {
            member.command("quiet");
        }
        // More than the bound, so that a server which stays behind exceeds it
        Thread.sleep(bound + 1_000);
        for (Member member : members) {
            if (!member.ended) {
                member.command("stop");
            }
        }
        for (Member member : members) {
            if (!member.ended) {
                member.awaitEnd();
            }
        }
        final Map<Integer, Long> truth = new HashMap<>();
        try (Statement statement = connection.createStatement();
                ResultSet row = statement.executeQuery("SELECT ID, VERSION FROM TRUTH")) {
            while (row.next()) {
                truth.put(row.getInt(1), row.getLong(2));
            }
        }
        truth.keySet().removeAll(unsent);
        for (Member member : members) {
            if (!member.ended) {
                final Map<Integer, Long> stale = new HashMap<>(truth);
                stale.entrySet().removeAll(member.last.entrySet());
                assertEquals(
                        "Keys whose version server " + member.number + " didn't serve at the end",
                        Collections.emptyMap(),
                        stale);
            }
        }
    }

    /**
     * For each change and each server that had the value before it, the milliseconds for which the
     * server went on serving that value, sorted. The time that this server or the one with the
     * change stood still doesn't count: they can't serve or send then. A change that a server may
     * have made without sending the removal, because it crashed, doesn't count either. Call it
     * after {@link #settleAndStop}.
     *
     * @param from counts only changes committed after this {@link System#nanoTime()}
     */
    List<Double> staleness(long from) {
        final List<Double> all = new ArrayList<>();
        for (Served last : served) {
            final Long change = committed.get(last.key + " " + (last.version + 1));
            final int writer = last.key % ClusterServer.MAX_SERVERS;
            if (change != null
                    && change >= from
                    && last.member.number != writer
                    && !unsent.contains(last.key)) {
                all.add(ranBetween(change, last.time, last.member.number, writer) / 1e6);
                last.member.samples++;
            }
        }
        for (Member member : members) {
            if (!member.ended) {
                assertTrue(
                        "Server " + member.number + " saw only " + member.samples + " changes",
                        member.samples >= 100);
            }
        }
        Collections.sort(all);
        return all;
    }

    /** The nanoseconds between two times without the pauses of the two servers. */
    private long ranBetween(long from, long to, int reader, int writer) {
        long ran = to - from;
        for (Member member : members) {
            if (member.number == reader || member.number == writer) {
                for (Pause pause : member.pauses) {
                    ran -= Math.max(0, Math.min(to, pause.to) - Math.max(from, pause.from));
                }
            }
        }
        return Math.max(0, ran);
    }

    @Override
    public void close() throws Exception {
        for (Member member : members) {
            member.process.destroyForcibly();
        }
        connection.close();
        database.shutdown();
    }

    private record Served(Member member, int key, long version, long time) {}

    private record Pause(long from, long to) {}

    /** One server's process. */
    final class Member {
        final int number;
        final Process process;
        private final File log;
        private final PrintWriter commands;
        private final Thread output;
        private final List<Pause> pauses = Collections.synchronizedList(new ArrayList<>());
        private final Map<Integer, Long> last = new ConcurrentHashMap<>();
        private int samples;

        /** Whether the test ended it before the others. */
        private boolean ended;

        private volatile int previousChanged = -1;
        private volatile int lastChanged = -1;
        private volatile boolean ready;
        private volatile long starting;
        private volatile long joined;
        private volatile long sent;

        Member(int number, Process process, File log) {
            this.number = number;
            this.process = process;
            this.log = log;
            commands = new PrintWriter(process.getOutputStream(), true, StandardCharsets.UTF_8);
            output = new Thread(this::readOutput, "server-" + number);
            output.setDaemon(true);
            output.start();
        }

        private void readOutput() {
            try (BufferedReader lines =
                    new BufferedReader(
                            new InputStreamReader(
                                    process.getInputStream(), StandardCharsets.UTF_8))) {
                for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                    final String[] words = line.split(" ");
                    switch (words[0]) {
                        case "JOINED":
                            starting = Long.parseLong(words[1]);
                            joined = Long.parseLong(words[2]);
                            break;
                        case "READY":
                            ready = true;
                            break;
                        case "W":
                            previousChanged = lastChanged;
                            lastChanged = Integer.parseInt(words[1]);
                            committed.put(words[1] + " " + words[2], Long.parseLong(words[3]));
                            break;
                        case "S":
                            served.add(
                                    new Served(
                                            this,
                                            Integer.parseInt(words[1]),
                                            Long.parseLong(words[2]),
                                            Long.parseLong(words[3])));
                            break;
                        case "F":
                            last.put(Integer.parseInt(words[1]), Long.parseLong(words[2]));
                            break;
                        case "SENT":
                            sent = Long.parseLong(words[2]);
                            break;
                        default:
                            // JGroups prints its address
                            break;
                    }
                }
            } catch (IOException e) {
                // The process was killed
            }
        }

        void command(String command) {
            commands.println(command);
        }

        void awaitJoined() throws InterruptedException {
            await("server " + number + " to join", START_SECONDS, () -> joined != 0 && ready);
        }

        /** The milliseconds from the start of its caches until it had joined. */
        long joinMillis() {
            return (joined - starting) / 1_000_000;
        }

        /** Makes the removals of an import at once, and returns the milliseconds this took. */
        long burst(int count) throws InterruptedException {
            sent = 0;
            final long start = System.nanoTime();
            command("burst " + count);
            await("the burst", START_SECONDS, () -> sent != 0);
            return (sent - start) / 1_000_000;
        }

        /** Stops the process where it is, as a long garbage collection or a suspended VM does. */
        void pause(long millis) throws Exception {
            final long from = System.nanoTime();
            signal("STOP");
            try {
                Thread.sleep(millis);
            } finally {
                pauses.add(new Pause(from, System.nanoTime()));
                signal("CONT");
            }
        }

        private void signal(String signal) throws Exception {
            final Process kill =
                    new ProcessBuilder("kill", "-" + signal, String.valueOf(process.pid())).start();
            if (kill.waitFor() != 0) {
                throw new IllegalStateException("kill -" + signal + " failed");
            }
        }

        /** Ends the process at once, as a crash does. */
        void crash() throws Exception {
            ended = true;
            process.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
            output.join(10_000);
            unsent.add(previousChanged);
            unsent.add(lastChanged);
            try (Statement statement = connection.createStatement();
                    ResultSet row = statement.executeQuery("SELECT ID, VERSION FROM TRUTH")) {
                while (row.next()) {
                    final long version = row.getLong(2);
                    if (row.getInt(1) % ClusterServer.MAX_SERVERS == number
                            && version > 1
                            && !committed.containsKey(row.getInt(1) + " " + version)) {
                        unsent.add(row.getInt(1));
                    }
                }
            }
        }

        /** Ends the server as Tomcat's shutdown does. */
        void stop() throws Exception {
            ended = true;
            command("stop");
            awaitEnd();
        }

        private void awaitEnd() throws Exception {
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                throw new AssertionError("Server " + number + " doesn't end, see " + log);
            }
            output.join(10_000);
            assertFalse("The output of server " + number, output.isAlive());
            assertEquals("Exit code of server " + number + ", see " + log, 0, process.exitValue());
        }

        private void await(String what, long seconds, Condition condition)
                throws InterruptedException {
            final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
            while (!condition.holds()) {
                if (System.nanoTime() > end || !process.isAlive()) {
                    throw new AssertionError("No sign of " + what + ", see " + log);
                }
                Thread.sleep(5);
            }
        }
    }

    @FunctionalInterface
    private interface Condition {
        boolean holds();
    }
}
