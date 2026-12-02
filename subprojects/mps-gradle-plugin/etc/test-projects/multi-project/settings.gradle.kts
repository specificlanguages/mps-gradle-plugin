// mps-to-json-exporter depends on mps-json as a Gradle project dependency. The MPS project of mps-to-json-exporter
// includes the sources of mps-json as a project library (see its .mps/libraries.xml).
rootProject.name = "multi-project"

include("mps-json", "mps-to-json-exporter")
project(":mps-json").projectDir = file("../mps-json")
project(":mps-to-json-exporter").projectDir = file("../mps-to-json-exporter")
