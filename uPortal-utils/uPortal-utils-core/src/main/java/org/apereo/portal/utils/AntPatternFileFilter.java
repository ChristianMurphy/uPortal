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
package org.apereo.portal.utils;

import com.google.common.collect.ImmutableSet;
import com.google.common.collect.ImmutableSet.Builder;
import java.io.File;
import java.io.FileFilter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.Assert;

/**
 * Accepts the files whose path matches one of the include patterns and none of the exclude
 * patterns. The patterns are those of Apache Ant, and upper and lower case are the same. {@code *}
 * is any text and {@code ?} any character within a name, and the name {@code **} is any number of
 * names. In an include pattern, {@code *} can also go across names. A pattern without {@code *} and
 * {@code ?} is the end of a path.
 */
public class AntPatternFileFilter implements FileFilter {
    /**
     * Apache Ant's default excludes: temporary files, and those of version control systems and
     * macOS
     */
    public static final Set<String> DEFAULT_EXCLUDES =
            ImmutableSet.of(
                    "**/*~",
                    "**/#*#",
                    "**/.#*",
                    "**/%*%",
                    "**/._*",
                    "**/CVS",
                    "**/CVS/**",
                    "**/.cvsignore",
                    "**/SCCS",
                    "**/SCCS/**",
                    "**/vssver.scc",
                    "**/.svn",
                    "**/.svn/**",
                    "**/.git",
                    "**/.git/**",
                    "**/.gitattributes",
                    "**/.gitignore",
                    "**/.gitmodules",
                    "**/.hg",
                    "**/.hg/**",
                    "**/.hgignore",
                    "**/.hgsub",
                    "**/.hgsubstate",
                    "**/.hgtags",
                    "**/.bzr",
                    "**/.bzr/**",
                    "**/.bzrignore",
                    "**/.DS_Store");

    /** The start of an absolute path, which counts as its first name */
    private static final Pattern ROOT =
            Pattern.compile(
                    File.separatorChar == '/'
                            ? "/"
                            : "[A-Za-z]:\\\\|\\\\\\\\[^\\\\]+\\\\[^\\\\]+\\\\");

    protected final Logger logger = LoggerFactory.getLogger(getClass());

    private final boolean acceptDirectories;
    private final boolean ignoreHidden;
    private final Collection<AntPattern> includes;
    private final Collection<AntPattern> excludes;

    public AntPatternFileFilter(
            boolean acceptDirectories,
            boolean ignoreHidden,
            String include,
            Collection<String> excludes) {
        Assert.notNull(include, "include must not be null");
        Assert.notNull(excludes, "excludes must not be null");
        this.includes = compile(ImmutableSet.of(include));
        this.excludes = compile(excludes);
        this.acceptDirectories = acceptDirectories;
        this.ignoreHidden = ignoreHidden;
    }

    public AntPatternFileFilter(
            boolean acceptDirectories,
            boolean ignoreHidden,
            Collection<String> includes,
            Collection<String> excludes) {
        Assert.notNull(includes, "includes must not be null");
        Assert.notNull(excludes, "excludes must not be null");
        this.includes = compile(includes);
        this.excludes = compile(excludes);
        this.acceptDirectories = acceptDirectories;
        this.ignoreHidden = ignoreHidden;
    }

    protected Collection<String> fixAntPatterns(Collection<String> patterns) {
        final Builder<String> fixedPatterns = ImmutableSet.builder();

        for (String pattern : patterns) {
            pattern = fixAntPattern(pattern);
            fixedPatterns.add(pattern);
        }

        return fixedPatterns.build();
    }

    private String fixAntPattern(String pattern) {
        pattern = FilenameUtils.separatorsToSystem(pattern);
        if (!StringUtils.containsAny(pattern, "*?")) {
            pattern = "**" + File.separatorChar + pattern;
        }
        return pattern;
    }

    @Override
    public boolean accept(File pathname) {
        if (ignoreHidden && pathname.isHidden()) {
            return false;
        }

        final String path;
        try {
            path = pathname.getCanonicalPath();
        } catch (IOException e) {
            throw new RuntimeException("Could not determine canonical path of: " + pathname, e);
        }

        return accept(pathname, path);
    }

    protected boolean accept(File pathname, final String path) {
        logger.debug("checking path: {}", path);
        final List<String> names = names(path);
        for (final AntPattern include : this.includes) {
            if ((acceptDirectories && pathname.isDirectory())
                    || include.matchesNames(names)
                    || include.matchesPath(path)) {

                logger.debug("{} matches include {}", path, include);
                for (final AntPattern exclude : this.excludes) {
                    if (exclude.matchesNames(names)) {
                        logger.debug("{} matches exclude {}", path, exclude);
                        logger.debug("denied path: {}", path);
                        return false;
                    } else if (logger.isTraceEnabled()) {
                        logger.trace("{} doesn't match exclude {}", path, exclude);
                    }
                }

                logger.debug("acepted path: {}", path);
                return true;
            } else if (logger.isTraceEnabled()) {
                logger.trace("{} doesn't match include {}", path, include);
            }
        }

        logger.debug("denied path: {}", path);
        return false;
    }

    private Collection<AntPattern> compile(Collection<String> patterns) {
        return fixAntPatterns(patterns).stream()
                .map(pattern -> new AntPattern(pattern, names(pattern)))
                .toList();
    }

    private static List<String> names(String path) {
        final List<String> names = new ArrayList<>();
        final Matcher root = ROOT.matcher(path);
        if (root.lookingAt()) {
            names.add(root.group());
            path = path.substring(root.end());
        }
        Collections.addAll(names, StringUtils.split(path, File.separatorChar));
        return names;
    }

    /**
     * True if the pattern matches the text. A {@code *} in it is any text, and a {@code ?} any
     * character.
     */
    private static boolean matchesText(String pattern, String text) {
        return matches(
                pattern.length(),
                p -> pattern.charAt(p) == '*',
                text.length(),
                (p, t) ->
                        pattern.charAt(p) == '?'
                                || Character.toUpperCase(pattern.charAt(p))
                                        == Character.toUpperCase(text.charAt(t)));
    }

    /**
     * Matches a pattern with wildcards, each of which is any number of parts. Only the last
     * wildcard seen takes one part more when the rest doesn't match, so the time stays short with
     * many of them.
     */
    private static boolean matches(
            int patternLength, IntPredicate isWildcard, int length, PartMatcher matcher) {
        int p = 0;
        int wildcard = -1;
        int next = 0;
        for (int t = 0; t < length; ) {
            if (p < patternLength && isWildcard.test(p)) {
                wildcard = p++;
                next = t;
            } else if (p < patternLength && matcher.matches(p, t)) {
                p++;
                t++;
            } else if (wildcard >= 0) {
                p = wildcard + 1;
                t = ++next;
            } else {
                return false;
            }
        }
        while (p < patternLength && isWildcard.test(p)) {
            p++;
        }
        return p == patternLength;
    }

    @FunctionalInterface
    private interface PartMatcher {
        boolean matches(int patternIndex, int index);
    }

    private record AntPattern(String pattern, List<String> patternNames) {
        /** True if the pattern matches name by name */
        boolean matchesNames(List<String> names) {
            return matches(
                    patternNames.size(),
                    p -> patternNames.get(p).equals("**"),
                    names.size(),
                    (p, n) -> matchesText(patternNames.get(p), names.get(n)));
        }

        /** True if the pattern matches the path as one text */
        boolean matchesPath(String path) {
            return matchesText(pattern, path);
        }

        @Override
        public String toString() {
            return pattern;
        }
    }
}
