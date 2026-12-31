# mps-gradle-plugin

Terms for building MPS projects with Gradle: how MPS projects map to Gradle projects, how MPS modules from elsewhere
reach a developer's machine and MPS projects, and how modules are made.

These terms apply to plugin and library code, comments, and user documentation wherever a concept from this glossary is
modeled—not to this repository's own Gradle build scripts, `buildSrc/`, CI workflows, or contributor and release docs.
Two narrow cases stay outside them: inside a scope limited to one side of the Gradle/MPS boundary (such as
`mps-project-model`, which knows only MPS, or a member on a type that already supplies the qualifier), a disambiguating
prefix (`MPS`, `Gradle`) may be omitted when the concept is unchanged (e.g. `BuildProject`, `MpsExtension.builds`); and
an API modeling an external tool's or format's own concept directly uses that tool's name even if the word appears under
`_Avoid_` for a different glossary term (e.g. `RunAnt.buildFile` for Ant's `-buildfile` on arbitrary Ant files).
Whenever code models a glossary concept itself (such as an MPS-generated **Ant build script** or a **listed module**),
use the glossary term and never its `_Avoid_` synonyms.

## Worlds

MPS runs in three settings that know modules and plugins differently. When a term or a decision is unclear, say which
world it is in and how it maps to the others.

**Design time**: A developer opens an **MPS project** in MPS, with its **project library entries** and the plugins
installed into that MPS. _Avoid_: IDE (when the world, not the program, is meant)

**Build time**: An **Ant build script** runs MPS in a mostly synthetic **MPS project**; the **MPS build project**
specifies which modules and plugins MPS loads.

**Make worker**: The MPS that the plugin runs for its **make tasks**, close to **build time** but taking some input in
**design time** form. It loads the **packaged modules** of every **artifact root** without reading the **MPS build
projects** that describe them.

## Projects

Bare "project" is ambiguous here and is not used: always say which kind.

**Gradle project**: A project of the Gradle build that applies the plugin. It holds one or more **MPS projects**.
_Avoid_: project (alone)

**MPS project**: A directory with an `.mps` directory, whose modules MPS opens together. _Avoid_: project (alone)

**Gradle build**: All **Gradle projects** that one Gradle invocation configures together. _Avoid_: build (alone, when an
**MPS build** could be meant)

**Gradle project dependency**: A dependency of a **Gradle project** on another **Gradle project** of the same **Gradle
build**. _Avoid_: in-build dependency, project dependency (alone, ambiguous with MPS module dependencies), internal
library

**Gradle module dependency**: A dependency of a **Gradle project** on a published component, such as an **external
library**. _Avoid_: external dependency, library dependency

## Builds

**MPS build project**: A root of an MPS build model that describes how its modules are built and packaged, and from
which MPS generates an **Ant build script**. _Avoid_: build project, project (alone), build script, MPS build script,
build model (that is the model holding it)

**Build solution**: The MPS solution whose models hold **MPS build projects**. _Avoid_: build module

**Artifacts directory**: The directory into which the **assemble step** of an **MPS build** puts what its **MPS build
project** packages, and where **Ant build scripts** of dependent **MPS build projects** find it. _Avoid_: artifacts
folder, build artifacts

**Ant build script**: The Ant file that MPS generates from an **MPS build project**. _Avoid_: build script (alone),
build file, MPS build script

**MPS build project dependency**: A dependency of an **MPS build project** on another **MPS build project**, whose
packaged modules its **Ant build script** finds in the other's **artifacts directory**. _Avoid_: build dependency

**MPS build**: One **MPS build project** as the plugin knows it, together with the Gradle tasks that generate and run
its **Ant build script**. _Avoid_: build (alone)

## Libraries

**External library**: A published zip of **packaged modules**, together with the **build solutions** whose **MPS build
projects** describe its layout and contents, so that **MPS build projects** of its users can depend on it. _Avoid_:
library (alone), dependency zip

**External libraries directory**: A directory containing extracted **external libraries** (by default
`build/dependencies`, populated by `resolveMpsLibraries`; a **Gradle project** may instead consume one or more
externally managed directories through `mps.externalLibraryDirectories`). Each is an **artifact root** and is typically
referenced by a **project library entry** at **design time**. _Avoid_: library directory, library folder, dependencies
directory, library root, library (alone)

**Artifact root**: A directory that the **make worker** searches recursively for **packaged modules** that an **MPS
build project** describes. It is an **artifacts directory** or contains artifacts directories at any depth, such as the
**external libraries directory** into which the plugin extracts **external libraries**. _Avoid_: artifacts root, library
root

**Project library entry**: One entry in an **MPS project**'s `.mps/libraries.xml`, naming a path that MPS scans
recursively for modules. _Avoid_: project library (alone), library (alone)

**Embedded dependency**: An **external library** or **Gradle project dependency** declared in `embedded` whose
**packaged modules** are included in a **Gradle project**'s own published zip, and which is therefore omitted from its
published dependencies. _Avoid_: shaded library

**Bundled dependency**: A non-MPS artifact (such as a JAR, executable, or resource) declared in
`mps.bundledDependencies` and placed in a directory of the source tree, typically for MPS stub solutions. _Avoid_: stub
dependency, embedded dependency

## Path variables

**Path variable**: A named path that MPS expands in `${name}` references of module and model paths. The plugin takes a
path variable and the **build project macro** of the same name from one configured value. _Avoid_: macro, path macro,
folder macro (MPS code calls them macros; its user interface calls them path variables)

**Build project macro**: A folder macro that an **MPS build project** declares, whose value comes from an Ant property
of the same name at **build time**. MPS maps build project macros to **path variables** differently by task: for
example, tests that an **Ant build script** launches see one named `mps.macro.<name>` as the **path variable** `<name>`.
_Avoid_: macro (alone), path variable

## Modules

MPS knows a module only when it is in the **repository**. Whether a module is a **source module** or a **packaged
module** depends on how it got there, so the same module can be one at **design time** and the other at **build time**
or in a **make task**. For example, a module of another **Gradle project** is often a **source module** at **design
time**, but a **packaged module** at **build time**, from that project's **artifacts directory**.

**Repository**: The modules that one running MPS knows. _Avoid_: module pool

**Module ID**: What identifies a module in the **repository**: usually a UUID, or, for a foreign module ID, `~` followed
by a name. A module reference holds its module ID and, only as a cached hint, its name. _Avoid_: UUID (when a module is
meant), module UUID, module reference.

**Project module**: A module that an **MPS project** contains. _Avoid_: internal module

**Listed module**: A module that the **MPS build project** of one of the **MPS builds** of a **Gradle project** lists.
It need not be a **project module** of the MPS project of the MPS build. _Avoid_: build module

**Own module**: A **listed module** or a **build solution** of a **Gradle project**. The plugin makes the own modules of
a Gradle project: listed modules in **make tasks**, build solutions in the **build solution make task**.

**External module**: A module that an **own module** refers to by **module ID** and that is no own module of the same
**Gradle project**, such as a module of another **Gradle project**, of an **external library** or of MPS. _Avoid_:
unlisted module, foreign module

**Project library contributor**: What adds the modules found under the **project library entries** of an **MPS project**
to the **repository**, both **source modules** and **packaged modules**.

**Plugin contributor**: What adds the modules that IDEA plugins declare as MPS libraries to the **repository**. _Avoid_:
plugin library

**Source module**: A module in the **repository** with its descriptor and models, compiled or not.

**Packaged module**: A module in the **repository** in packaged, always compiled form: a jar with the module's
descriptor, from the MPS distribution, an **external library** or an **artifacts directory**. _Avoid_: packaged
artifact, external module

## Make tasks

The verb "make" stays for what MPS does: it makes (generates and compiles) modules.

**Make task**: A Gradle task in which MPS makes (generates and compiles) modules in the **make worker**: a single
module, the modules of one **module cycle**, or the **build solutions**. _Avoid_: module make, make (as a noun), module
generation, generate task (MPS also compiles), single make task (that is the MPS build-language option below)

**Make request**: What a **make task** sends to the **make worker**: the descriptors of the modules to load, the IDs of
the modules among them for MPS to make, the generator options and the Java level.

**Module cycle**: A set of modules that depend on each other cyclically and therefore go through one **make task**
together. _Avoid_: chunk (the `<chunk>` of an **Ant build script** is a generation batch, not a cycle)

**Output root**: The directory into which MPS generates the sources of a module, set by `generatorOutputPath` in its
module descriptor: by default `source_gen` in the module directory, or `generator/source_gen` for a generator. MPS keeps
generation caches next to it, in a directory with the suffix `.caches`. _Avoid_: source_gen (when the descriptor may set
another directory), generator output path (the attribute, not the directory)

**Build solution make task**: The **make task** of the **build solutions**, `makeBuildSolutionsUsingWorker` (invoked
through the `generateAntBuildScripts` lifecycle task), whose output is the **Ant build scripts** themselves. _Avoid_:
build solution make, build script generation

**Single make task**: The experimental option "Execute a complete MPS make task" (`BuildMPSPlugin.useMakeTask`) of the
MPS plugin settings of an **MPS build project**, in which the **generate step** has MPS generate and compile all its
modules at once, so that the **assemble step** does not compile them again. It only shares its words with **make task**.
_Avoid_: single make

**Generate step**: The `generate` target of an **Ant build script**, which generates and compiles the modules of its
**MPS build project**; the part that **make tasks** replace. _Avoid_: generation (when compilation is meant too)

**Assemble step**: The `assemble` target of an **Ant build script**, which compiles the generated sources again and
packages the modules.
