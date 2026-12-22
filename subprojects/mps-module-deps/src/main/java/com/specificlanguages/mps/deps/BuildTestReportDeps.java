package com.specificlanguages.mps.deps;

import java.util.Objects;

/**
 * Portable test-report specification extracted from a {@code BuildAspect_MpsTestModules} aspect of an MPS build
 * project.
 *
 * @param reportsDir directory where Ant writes the test report XMLs (relative to the build solution directory, or
 *     macro-relative)
 * @param openTestReport whether {@code openTestReport} selects legacy JUnit XMLs, {@code open-test-report.xml}, or is
 *     dynamic
 */
public record BuildTestReportDeps(PathSpec reportsDir, OpenTestReportMode openTestReport)
        implements Comparable<BuildTestReportDeps> {
    public enum OpenTestReportMode {
        LEGACY("legacy"),
        OPENTEST("opentest"),
        DYNAMIC("dynamic");

        private final String jsonValue;

        OpenTestReportMode(String jsonValue) {
            this.jsonValue = jsonValue;
        }

        public String jsonValue() {
            return jsonValue;
        }

        public static OpenTestReportMode fromJsonValue(String value) {
            for (OpenTestReportMode mode : values()) {
                if (mode.jsonValue.equals(value)) {
                    return mode;
                }
            }
            throw new ModuleDepsFormatException("Unknown openTestReport mode '" + value + "'");
        }
    }

    public BuildTestReportDeps {
        Objects.requireNonNull(reportsDir, "reportsDir");
        Objects.requireNonNull(openTestReport, "openTestReport");
    }

    @Override
    public int compareTo(BuildTestReportDeps other) {
        int cmp = reportsDir.compareTo(other.reportsDir);
        return cmp != 0 ? cmp : openTestReport.compareTo(other.openTestReport);
    }
}
