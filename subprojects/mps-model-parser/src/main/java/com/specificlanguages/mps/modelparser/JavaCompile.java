package com.specificlanguages.mps.modelparser;

/** How MPS compiles a module, from the {@code compile} attribute of its Java facet. */
public enum JavaCompile {
    /** MPS compiles the generated sources into {@code classes_gen}. */
    MPS,

    /** Classes come from elsewhere (typically {@code lib/} jars); MPS doesn't compile the module. */
    EXT,

    /** The module is generated but not compiled. */
    OFF,

    /** The module has no Java facet. */
    NONE,
}
