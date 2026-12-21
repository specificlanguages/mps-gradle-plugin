# MPS model parser

A Java library that reads JetBrains MPS files without MPS: models in XML persistence version 9, module descriptors, the
module list of MPS projects, and the build projects of MPS build models.

It is not published on its own: the plugins of this repository bundle it through the `bundled` configuration (see
[CONTRIBUTING](../../CONTRIBUTING.md#bundled-libraries)).

## Models

`ModelXmlParser.parse` reads a `.mps` file or a file-per-root model (passing the `.model` header file or its model
directory, combining sibling `*.mpsr` files in filename order) into a `ParsedModel`. The `parse(Path, FileReader)`
overload reads each file one at a time through the supplied reader. Concepts, properties and links of its `ModelNode`s
are identified by their stable ids (`MetaId`: the language UUID and the concept and feature ids), resolved through the
registry of the model, so they don't depend on the short indexes of the file.

```java
ParsedModel model = ModelXmlParser.parse(modelFile);
for (ModelNode root : model.roots()) {
    String name = root.property(1169194664001L); // INamedConcept.name, null if not set
}
```

`ModelXmlParser.parse` doesn't support other persistence versions or the binary (`.mpb`) format.

`ModelXmlParser.readLanguageImports` reads only the header of a model file, a `.mps` file or the `.model` header file of
the file-per-root format, and returns the languages and devkits that the model uses and the languages that it engages on
generation as `ModelLanguageImports`. It stops reading at the end of the header.

## Module descriptors

`ModuleDescriptors.parse` reads a language (`.mpl`), solution (`.msd`) or devkit (`.devkit`) descriptor into a list of
`ModuleDescriptor`s: a `Language` followed by its `Generator`s (each a module of its own), a `Solution`, or a `DevKit`.
`Language`, `Generator` and `Solution` implement `ModelModule`, which holds the dependencies, facets, model roots and
output root that devkits don't have. Module references are kept as module IDs, also between a language and its
generators, and `${module}` is expanded in paths. Dependencies are grouped by their `scope` attribute (or `default` when
omitted); parsing fails on a blank `scope` attribute. Model roots and Java libraries under other path variables are left
out, except model roots of the `default` type (the only model root type from which reading models is supported): parsing
fails if one uses another path variable. Parsing also fails on model roots of other types than `default` and the stub
model roots of MPS (`java_classes`, `jdk`, `kotlin_common`, `java_source_stubs`). The output root
(`generatorOutputPath`) and the classes directory get the defaults of MPS when the descriptor doesn't set them.
`ModuleDescriptors.readProjectModulePaths` reads the module descriptor paths listed in an MPS project's
`.mps/modules.xml`, resolved against the MPS project directory, the parent of `.mps`.

## Build projects

`BuildProjects.read`, in package `com.specificlanguages.mps.modelparser.build`, reads the `BuildProject` roots of a
parsed build model (`jetbrains.mps.build` and `jetbrains.mps.build.mps`): the node reference, name, generated Ant build
script, `BuildProjectDependency` targets, generator options, Java level, and whether the module tests plugin is applied.
`BuildProject.listedModules` resolves listed module descriptor paths on demand, taking folder macro values from the
given overrides or else from their default paths.
