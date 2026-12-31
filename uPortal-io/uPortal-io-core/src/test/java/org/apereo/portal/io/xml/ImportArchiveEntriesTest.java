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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.commons.compress.archivers.ArchiveEntry;
import org.apache.commons.compress.archivers.ArchiveOutputStream;
import org.apache.commons.compress.archivers.ar.ArArchiveEntry;
import org.apache.commons.compress.archivers.ar.ArArchiveOutputStream;
import org.apache.commons.compress.archivers.cpio.CpioArchiveEntry;
import org.apache.commons.compress.archivers.cpio.CpioArchiveOutputStream;
import org.apache.commons.compress.archivers.cpio.CpioConstants;
import org.apache.commons.compress.archivers.jar.JarArchiveEntry;
import org.apache.commons.compress.archivers.jar.JarArchiveOutputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.archivers.tar.TarConstants;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameter;
import org.junit.runners.Parameterized.Parameters;
import org.springframework.core.io.ByteArrayResource;

/** Entries of an archive are unpacked only inside the temporary directory of the import. */
@RunWith(Parameterized.class)
public class ImportArchiveEntriesTest {

    @Parameters(name = "{0}")
    public static Object[] types() {
        return new Object[] {"zip", "jar", "tar", "tar.gz", "tar.bz2", "cpio", "ar"};
    }

    @Parameter public String type;

    @Rule public TemporaryFolder folder = new TemporaryFolder();

    /** The files that the import found, with their content, or null if it did not start */
    private Map<String, String> imported;

    private File importedDirectory;

    private final JaxbPortalDataHandlerService service =
            new JaxbPortalDataHandlerService() {
                @Override
                public void importDataDirectory(
                        File directory, String pattern, BatchImportOptions options) {
                    importedDirectory = directory;
                    imported = read(directory.toPath());
                }
            };

    @Test
    public void unpacksEntriesInsideTheDirectory() throws Exception {
        importArchive("a.xml", "user/b.xml", "./user/c.xml", "user/../group/d.xml", "..e.xml");

        assertEquals(
                Map.of(
                        "a.xml", "content of a.xml",
                        "user/b.xml", "content of user/b.xml",
                        "user/c.xml", "content of ./user/c.xml",
                        "group/d.xml", "content of user/../group/d.xml",
                        "..e.xml", "content of ..e.xml"),
                imported);
        assertFalse(importedDirectory.exists());
    }

    @Test
    public void refusesAnEntryWithAPathOutsideTheDirectory() throws Exception {
        final String name = folder.getRoot().getName() + ".xml";
        final Path outside = Path.of(System.getProperty("java.io.tmpdir"), name);

        for (String entry : new String[] {"../" + name, "user/../../" + name}) {
            assertRefuses(entry);
            assertFalse(entry, Files.exists(outside));
        }
    }

    @Test
    public void refusesAnEntryWithAnAbsolutePath() throws Exception {
        final Path outside = folder.getRoot().toPath().resolve("absolute.xml");

        // Formats of archives write names with slashes, on Windows too
        assertRefuses(outside.toString().replace(File.separatorChar, '/'));

        assertFalse(Files.exists(outside));
    }

    private void assertRefuses(String entry) throws Exception {
        final IllegalArgumentException e =
                assertThrows(
                        IllegalArgumentException.class, () -> importArchive("first.xml", entry));

        assertTrue(e.getMessage(), e.getMessage().contains("'" + entry + "'"));
        assertNull(imported);
    }

    @Test
    public void unpacksDirectoriesAndTheLastEntryOfAName() throws Exception {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ArchiveOutputStream<ArchiveEntry> archive = archive(bytes)) {
            if (type.startsWith("tar") || type.equals("zip") || type.equals("jar")) {
                for (String directory : new String[] {"./", "user/"}) {
                    archive.putArchiveEntry(entry(directory, 0));
                    archive.closeArchiveEntry();
                }
            }
            add(archive, "user/a.xml", "first");
            add(archive, "./user/a.xml", "second");
        }

        importArchive(bytes);

        assertEquals(Map.of("user/a.xml", "second"), imported);
    }

    @Test
    public void comparesWholeNamesOfDirectories() throws Exception {
        final File directory = folder.newFolder("data");

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        JaxbPortalDataHandlerService.resolveEntry(
                                directory, entry("../data2/a.xml", 1)));
        assertEquals(
                new File(directory.getCanonicalFile(), "a.xml"),
                JaxbPortalDataHandlerService.resolveEntry(
                        new File(directory, "../data"), entry("a.xml", 1)));
    }

    @Test
    public void refusesALink() throws Exception {
        final List<ArchiveEntry> links = new ArrayList<>();
        if (type.startsWith("tar")) {
            for (byte flag : new byte[] {TarConstants.LF_SYMLINK, TarConstants.LF_LINK}) {
                final TarArchiveEntry link = new TarArchiveEntry("link.xml", flag);
                link.setLinkName("a.xml");
                links.add(link);
            }
        } else if (type.equals("cpio")) {
            final CpioArchiveEntry link = new CpioArchiveEntry("link.xml");
            link.setMode(CpioConstants.C_ISLNK);
            links.add(link);
        }
        assumeFalse("No links, or known only at the end of the archive", links.isEmpty());

        for (ArchiveEntry link : links) {
            final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (ArchiveOutputStream<ArchiveEntry> archive = archive(bytes)) {
                archive.putArchiveEntry(link);
                archive.closeArchiveEntry();
            }

            final IllegalArgumentException e =
                    assertThrows(IllegalArgumentException.class, () -> importArchive(bytes));

            assertTrue(e.getMessage(), e.getMessage().contains("'link.xml' is a link"));
            assertNull(imported);
        }
    }

    private void importArchive(String... names) throws IOException {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ArchiveOutputStream<ArchiveEntry> archive = archive(bytes)) {
            for (String name : names) {
                add(archive, name, "content of " + name);
            }
        }
        importArchive(bytes);
    }

    private void add(ArchiveOutputStream<ArchiveEntry> archive, String name, String text)
            throws IOException {
        final byte[] content = text.getBytes(UTF_8);
        archive.putArchiveEntry(entry(name, content.length));
        archive.write(content);
        archive.closeArchiveEntry();
    }

    private void importArchive(ByteArrayOutputStream bytes) {
        service.importDataArchive(
                new ByteArrayResource(bytes.toByteArray()) {
                    @Override
                    public String getFilename() {
                        return "data." + type;
                    }
                },
                null);
    }

    @SuppressWarnings("unchecked")
    private ArchiveOutputStream<ArchiveEntry> archive(OutputStream out) throws IOException {
        final ArchiveOutputStream<? extends ArchiveEntry> archive;
        switch (type) {
            case "zip":
                archive = new ZipArchiveOutputStream(out);
                break;
            case "jar":
                archive = new JarArchiveOutputStream(out);
                break;
            case "cpio":
                archive = new CpioArchiveOutputStream(out);
                break;
            case "ar":
                archive = new ArArchiveOutputStream(out);
                ((ArArchiveOutputStream) archive)
                        .setLongFileMode(ArArchiveOutputStream.LONGFILE_BSD);
                break;
            case "tar.gz":
                archive = tar(new GzipCompressorOutputStream(out));
                break;
            case "tar.bz2":
                archive = tar(new BZip2CompressorOutputStream(out));
                break;
            default:
                archive = tar(out);
        }
        return (ArchiveOutputStream<ArchiveEntry>) archive;
    }

    private static TarArchiveOutputStream tar(OutputStream out) {
        final TarArchiveOutputStream tar = new TarArchiveOutputStream(out);
        tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
        return tar;
    }

    private ArchiveEntry entry(String name, long size) {
        switch (type) {
            case "zip":
                return new ZipArchiveEntry(name);
            case "jar":
                return new JarArchiveEntry(name);
            case "cpio":
                return new CpioArchiveEntry(name, size);
            case "ar":
                return new ArArchiveEntry(name, size);
            default:
                // Keeps the slash at the start of a name
                final TarArchiveEntry entry = new TarArchiveEntry(name, true);
                entry.setSize(size);
                return entry;
        }
    }

    private static Map<String, String> read(Path directory) {
        try (Stream<Path> files = Files.walk(directory)) {
            final Map<String, String> result = new TreeMap<>();
            for (Path file : files.filter(Files::isRegularFile).collect(Collectors.toList())) {
                result.put(
                        directory.relativize(file).toString().replace(File.separatorChar, '/'),
                        Files.readString(file));
            }
            return result;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
