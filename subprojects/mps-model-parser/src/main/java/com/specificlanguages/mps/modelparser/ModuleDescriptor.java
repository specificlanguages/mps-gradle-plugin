package com.specificlanguages.mps.modelparser;

import java.nio.file.Path;
import java.util.Objects;

/**
 * The parts of a module descriptor ({@code .mpl}, {@code .msd}, {@code .devkit}, or a generator in an {@code .mpl})
 * that decide which modules a module needs and where it writes. Module references are kept as module IDs, also those
 * between a language and its generators.
 *
 * <p>A module is either a {@link ModelModule} ({@link Language}, {@link Generator} or {@link Solution}) or a
 * {@link DevKit}.
 */
public sealed interface ModuleDescriptor permits ModelModule, DevKit {

    /** The default dependency scope, also used when a {@code <dependency>} element has no {@code scope} attribute. */
    String SCOPE_DEFAULT = "default";

    /** The {@code design} dependency scope, which MPS uses to order generators and leaves off the class path. */
    String SCOPE_DESIGN = "design";

    /**
     * The {@code generate-into} dependency scope: for a language, languages it generates into, whose runtimes the code
     * generated from it needs.
     */
    String SCOPE_GENERATE_INTO = "generate-into";

    /**
     * The {@code extends} dependency scope, used when a module extends another (for example, one generator extending
     * another).
     */
    String SCOPE_EXTENDS = "extends";

    /** The name of the module. */
    String name();

    /** The module ID. */
    ModuleId id();

    /** The descriptor file; for a generator, the descriptor of its language. */
    Path file();

    /** The directory that {@code ${module}} expands to. */
    default Path moduleDirectory() {
        return Objects.requireNonNull(file().getParent(), "parent of file");
    }
}
