package com.specificlanguages.mps.deps;

import java.nio.file.Path;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Shared MPS build-language meta IDs and Ant build script path resolution rules used by both the MPS-API extractor
 * ({@code com.specificlanguages.mps.deps.extractor}) and the streaming XML build-solution parser
 * ({@code com.specificlanguages.mps.deps.xml}).
 */
public final class BuildLanguageIds {
    public static final String LANG_CORE_ID = "ceab5195-25ea-4f22-9b92-103b95ca8c0c";
    public static final String LANG_BUILD_ID = "798100da-4f0a-421a-b991-71f8c50ce5d2";
    public static final String LANG_BUILD_MPS_ID = "0cf935df-4699-4e9c-a132-fa109541cba3";
    public static final String LANG_BUILD_MPS_TESTS_ID = "3600cb0a-44dd-4a5b-9968-22924406419e";

    public static final UUID LANG_CORE = UUID.fromString(LANG_CORE_ID);
    public static final UUID LANG_BUILD = UUID.fromString(LANG_BUILD_ID);
    public static final UUID LANG_BUILD_MPS = UUID.fromString(LANG_BUILD_MPS_ID);
    public static final UUID LANG_BUILD_MPS_TESTS = UUID.fromString(LANG_BUILD_MPS_TESTS_ID);

    public static final long INAMED_CONCEPT_ID = 1169194658468L;
    public static final long INAMED_NAME_PROPERTY_ID = 1169194664001L;

    public static final long BUILD_PROJECT_CONCEPT_ID = 5617550519002745363L;
    public static final long BUILD_PROJECT_INTERNAL_BASE_DIRECTORY_PROPERTY_ID = 5204048710541015587L;
    public static final long BUILD_PROJECT_SCRIPTS_DIR_LINK_ID = 4796668409958418110L;
    public static final long BUILD_PROJECT_FILE_NAME_PROPERTY_ID = 4915877860348071612L;
    public static final long BUILD_PROJECT_PLUGINS_LINK_ID = 6647099934206700656L;
    public static final long BUILD_PROJECT_DEPENDENCIES_LINK_ID = 5617550519002745381L;

    public static final long BUILD_PROJECT_DEPENDENCY_CONCEPT_ID = 4993211115183325728L;
    public static final long BUILD_PROJECT_DEPENDENCY_SCRIPT_LINK_ID = 5617550519002745380L;

    public static final long BUILD_SOURCE_PROJECT_RELATIVE_PATH_CONCEPT_ID = 5481553824944787378L;
    public static final long BUILD_RELATIVE_PATH_CONCEPT_ID = 7321017245476976379L;
    public static final long BUILD_RELATIVE_PATH_COMPOSITE_PART_LINK_ID = 7321017245477039051L;
    public static final long BUILD_COMPOSITE_PATH_CONCEPT_ID = 8618885170173601777L;
    public static final long BUILD_COMPOSITE_PATH_HEAD_PROPERTY_ID = 8618885170173601779L;
    public static final long BUILD_COMPOSITE_PATH_TAIL_LINK_ID = 8618885170173601778L;

    public static final long BUILD_MODULE_TESTS_PLUGIN_CONCEPT_ID = 4005526075820600484L;

    private static final String DEFAULT_ANT_BUILD_SCRIPT_FILE_NAME = "build.xml";

    private BuildLanguageIds() {}

    /** Parses a {@code BuildProject.internalBaseDirectory} property into a normalized relative path. */
    public static Path baseRelative(@Nullable String internalBaseDirectory) {
        return internalBaseDirectory == null || internalBaseDirectory.isEmpty()
                ? Path.of("")
                : Path.of(internalBaseDirectory.replace('\\', '/'));
    }

    /**
     * Resolves the Ant build script path from {@code baseDirectory} (absolute or relative), an optional
     * project-relative {@code scriptsDirRelative}, and an optional {@code fileName} (defaulting to {@code build.xml}).
     */
    public static Path resolveAntBuildScript(
            Path baseDirectory, @Nullable String scriptsDirRelative, @Nullable String fileName) {
        Path scriptsDir = scriptsDirRelative == null || scriptsDirRelative.isEmpty()
                ? baseDirectory
                : baseDirectory.resolve(scriptsDirRelative);
        String antFileName = fileName == null || fileName.isEmpty() ? DEFAULT_ANT_BUILD_SCRIPT_FILE_NAME : fileName;
        return scriptsDir.resolve(antFileName).normalize();
    }
}
