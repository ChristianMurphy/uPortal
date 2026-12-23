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
package org.apereo.portal.io.xml;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.support.XmlWebApplicationContext;

/**
 * Starts the portal's root context, as {@code PortalWebAppInitializer} does, and checks that the
 * import and export permissions know every type of data. Their target provider reads the types
 * once, while the context starts, so this depends on the order in which the beans are created.
 */
public class ImportPermissionTargetsTest {

    @Rule public TemporaryFolder portalHome = new TemporaryFolder();

    private XmlWebApplicationContext context;
    private String portalHomeBefore;

    /** Keeps the database in memory while the test runs. */
    private Connection database;

    @Before
    public void setUp() throws Exception {
        final String url = "jdbc:hsqldb:mem:ImportPermissionTargetsTest";
        database = DriverManager.getConnection(url, "sa", "");
        createTables();
        Files.write(
                portalHome.newFile("uPortal.properties").toPath(),
                Arrays.asList(
                        "hibernate.connection.driver_class=org.hsqldb.jdbc.JDBCDriver",
                        "hibernate.connection.url=" + url,
                        "hibernate.connection.username=sa",
                        "hibernate.connection.password=",
                        "hibernate.connection.validationQuery=select 1 from"
                                + " INFORMATION_SCHEMA.SYSTEM_USERS",
                        "hibernate.dialect=org.hibernate.dialect.HSQLDialect",
                        "org.apereo.portal.ehcache.filename=ehcache-no-jgroups.xml"),
                StandardCharsets.ISO_8859_1);
        portalHomeBefore = System.setProperty("portal.home", portalHome.getRoot().getPath());
        context = new XmlWebApplicationContext();
        context.setServletContext(
                new MockServletContext("file:src/main/webapp") {
                    @Override
                    public String getRealPath(String path) {
                        // The search index is written there
                        return new File(portalHome.getRoot(), path).getPath();
                    }
                });
        context.setConfigLocation("classpath:/properties/contexts/*.xml");
        context.refresh();
    }

    /** The tables and sequences of uPortal's schema export, without indexes and constraints. */
    private void createTables() throws Exception {
        try (BufferedReader schema =
                        new BufferedReader(
                                new InputStreamReader(
                                        getClass()
                                                .getResourceAsStream(
                                                        "/org/apereo/portal/hibernate/ddl/hsqldb.sql"),
                                        StandardCharsets.UTF_8));
                Statement statement = database.createStatement()) {
            for (String line = schema.readLine(); line != null; line = schema.readLine()) {
                if (line.matches("create (table|sequence) .*")) {
                    statement.execute(line);
                }
            }
            // VersionVerifier compares these with the productVersions of applicationContext.xml
            int id = 0;
            for (String unit : Arrays.asList("PortalDb", "RawEventsDb", "AggrEventsDb")) {
                statement.execute(
                        "INSERT INTO UP_VERSION (VERSION_ID, ENTITY_VERSION, PRODUCT, MAJOR_VER,"
                                + " MINOR_VER, PATCH_VER) VALUES ("
                                + id++
                                + ", 0, '"
                                + unit
                                + "', 4, 1, 0)");
            }
        }
    }

    @After
    public void tearDown() throws SQLException {
        if (context != null) {
            context.close();
        }
        database.close();
        if (portalHomeBefore == null) {
            System.clearProperty("portal.home");
        } else {
            System.setProperty("portal.home", portalHomeBefore);
        }
    }

    @Test
    public void everyTypeOfDataIsATargetOfTheImportPermission() {
        final Set<String> types = new TreeSet<>();
        for (IPortalDataType type :
                context.getBean(IPortalDataHandlerService.class).getExportPortalDataTypes()) {
            types.add(type.getTypeId());
        }
        assertFalse(types.isEmpty());

        final Set<String> targets = new TreeSet<>();
        context.getBean(IPermissionTargetProviderRegistry.class)
                .getTargetProvider("portalDataTypeTargetProvider")
                .searchTargets("")
                .forEach(target -> targets.add(target.getKey()));

        assertEquals(types, targets);
    }
}
