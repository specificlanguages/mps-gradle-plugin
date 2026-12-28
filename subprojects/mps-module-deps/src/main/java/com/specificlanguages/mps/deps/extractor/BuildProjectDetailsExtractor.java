package com.specificlanguages.mps.deps.extractor;

import com.specificlanguages.mps.deps.BuildInputDeps;
import com.specificlanguages.mps.deps.BuildTestReportDeps;
import com.specificlanguages.mps.deps.BuildTestReportDeps.OpenTestReportMode;
import com.specificlanguages.mps.deps.PathSpec;
import org.jetbrains.mps.openapi.language.SAbstractConcept;
import org.jetbrains.mps.openapi.language.SConcept;
import org.jetbrains.mps.openapi.language.SContainmentLink;
import org.jetbrains.mps.openapi.language.SProperty;
import org.jetbrains.mps.openapi.model.SNode;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import static com.specificlanguages.mps.deps.extractor.BuildProjectNodeExtractor.LANG_BUILD;
import static com.specificlanguages.mps.deps.extractor.BuildProjectNodeExtractor.LANG_BUILD_MPS;
import static com.specificlanguages.mps.deps.extractor.BuildProjectNodeExtractor.LANG_BUILD_MPS_TESTS;
import static com.specificlanguages.mps.deps.extractor.BuildProjectNodeExtractor.child;
import static com.specificlanguages.mps.deps.extractor.BuildProjectNodeExtractor.children;
import static com.specificlanguages.mps.deps.extractor.BuildProjectNodeExtractor.concept;
import static com.specificlanguages.mps.deps.extractor.BuildProjectNodeExtractor.firstChild;
import static com.specificlanguages.mps.deps.extractor.BuildProjectNodeExtractor.isStandardPathConcept;
import static com.specificlanguages.mps.deps.extractor.BuildProjectNodeExtractor.prop;
import static com.specificlanguages.mps.deps.extractor.BuildProjectNodeExtractor.property;

/**
 * Single-pass extractor of build inputs, layout entries, test report configurations, and unknown concepts inside a
 * {@code BuildProject} root.
 */
final class BuildProjectDetailsExtractor {
    private static final SConcept BUILD_VARIABLE_MACRO =
            concept(LANG_BUILD, 3767587139141066978L, "jetbrains.mps.build.structure.BuildVariableMacro");
    private static final SContainmentLink BUILD_VARIABLE_MACRO_INITIAL_VALUE =
            child(LANG_BUILD, 3767587139141066978L, 2755237150521975432L, "initialValue");
    private static final SConcept BUILD_VARIABLE_MACRO_INIT_WITH_FILE_CONTENT = concept(
            LANG_BUILD, 8404904817668627802L, "jetbrains.mps.build.structure.BuildVariableMacroInitWithFileContent");
    private static final SContainmentLink BUILD_VARIABLE_MACRO_INIT_WITH_FILE_CONTENT_FILE_NAME =
            child(LANG_BUILD, 8404904817668627802L, 8404904817668744912L, "fileName");
    private static final SConcept BUILD_VARIABLE_MACRO_INIT_WITH_VALUE_FROM_FILE = concept(
            LANG_BUILD, 244868996532550359L, "jetbrains.mps.build.structure.BuildVariableMacroInitWithValueFromFile");
    private static final SContainmentLink BUILD_VARIABLE_MACRO_INIT_WITH_VALUE_FROM_FILE_FILE_NAME =
            child(LANG_BUILD, 244868996532550359L, 244868996532550360L, "fileName");
    private static final Set<SAbstractConcept> BUILD_VARIABLE_MACRO_NO_FILE_INITS = Set.of(
            concept(LANG_BUILD, 2755237150521975431L, "jetbrains.mps.build.structure.BuildVariableMacroInitWithString"),
            concept(LANG_BUILD, 244868996532454372L, "jetbrains.mps.build.structure.BuildVariableMacroInitWithDate"));

    private static final SConcept BUILD_SOURCE_ARCHIVE_RELATIVE_PATH =
            concept(LANG_BUILD, 2539347366864541544L, "jetbrains.mps.build.structure.BuildSourceArchiveRelativePath");
    private static final SContainmentLink BUILD_SOURCE_ARCHIVE_RELATIVE_PATH_ARCHIVE =
            child(LANG_BUILD, 2539347366864541544L, 2539347366864648268L, "archivePath");

    private static final SContainmentLink BUILD_STRING_PARTS =
            child(LANG_BUILD, 4380385936562003279L, 4903714810883783243L, "parts");
    private static final SConcept BUILD_TEXT_STRING_PART =
            concept(LANG_BUILD, 4903714810883702019L, "jetbrains.mps.build.structure.BuildTextStringPart");
    private static final SProperty BUILD_TEXT_STRING_PART_TEXT =
            prop(LANG_BUILD, 4903714810883702019L, 4903714810883755350L, "text");
    private static final SConcept BUILD_VAR_REF_STRING_PART =
            concept(LANG_BUILD, 4903714810883702017L, "jetbrains.mps.build.structure.BuildVarRefStringPart");

    private static final SConcept BUILD_INPUT_FILES =
            concept(LANG_BUILD, 5248329904287794596L, "jetbrains.mps.build.structure.BuildInputFiles");
    private static final SContainmentLink BUILD_INPUT_FILES_DIR =
            child(LANG_BUILD, 5248329904287794596L, 5248329904287794598L, "dir");
    private static final SContainmentLink BUILD_INPUT_FILES_SELECTORS =
            child(LANG_BUILD, 5248329904287794596L, 5248329904287794679L, "selectors");
    private static final SConcept BUILD_INPUT_SINGLE_FILE =
            concept(LANG_BUILD, 5248329904287794582L, "jetbrains.mps.build.structure.BuildInputSingleFile");
    private static final SContainmentLink BUILD_INPUT_SINGLE_FILE_PATH =
            child(LANG_BUILD, 5248329904287794582L, 5248329904287794586L, "path");
    private static final SConcept BUILD_INPUT_SINGLE_FILE_ABSOLUTE_PATH = concept(
            LANG_BUILD, 8266314125996864018L, "jetbrains.mps.build.structure.BuildInputSingleFileAbsolutePath");
    private static final SProperty BUILD_INPUT_SINGLE_FILE_ABSOLUTE_PATH_PATH =
            prop(LANG_BUILD, 8266314125996864018L, 8266314125996864019L, "path");
    private static final SConcept BUILD_INPUT_SINGLE_FOLDER =
            concept(LANG_BUILD, 2303926226081001727L, "jetbrains.mps.build.structure.BuildInputSingleFolder");
    private static final SContainmentLink BUILD_INPUT_SINGLE_FOLDER_PATH =
            child(LANG_BUILD, 2303926226081001727L, 2303926226081001728L, "path");
    private static final SConcept BUILD_INPUT_FOLDERS =
            concept(LANG_BUILD, 7866279537988666687L, "jetbrains.mps.build.structure.BuildInputFolders");
    private static final SContainmentLink BUILD_INPUT_FOLDERS_DIR =
            child(LANG_BUILD, 7866279537988666687L, 7866279537988666690L, "dir");
    private static final SContainmentLink BUILD_INPUT_FOLDERS_SELECTORS =
            child(LANG_BUILD, 7866279537988666687L, 7866279537988666691L, "selectors");

    private static final SConcept BUILD_FILE_INCLUDE_SELECTOR =
            concept(LANG_BUILD, 5248329904288051100L, "jetbrains.mps.build.structure.BuildFileIncludeSelector");
    private static final SProperty BUILD_FILE_INCLUDE_SELECTOR_PATTERN =
            prop(LANG_BUILD, 5248329904288051100L, 5248329904288051101L, "pattern");
    private static final SConcept BUILD_FILE_EXCLUDE_SELECTOR =
            concept(LANG_BUILD, 5248329904288051111L, "jetbrains.mps.build.structure.BuildFileExcludeSelector");
    private static final SProperty BUILD_FILE_EXCLUDE_SELECTOR_PATTERN =
            prop(LANG_BUILD, 5248329904288051111L, 5248329904288051112L, "pattern");
    private static final SConcept BUILD_FILE_INCLUDES_SELECTOR =
            concept(LANG_BUILD, 8654221991637384182L, "jetbrains.mps.build.structure.BuildFileIncludesSelector");
    private static final SProperty BUILD_FILE_INCLUDES_SELECTOR_PATTERN =
            prop(LANG_BUILD, 8654221991637384182L, 8654221991637384184L, "pattern");

    private static final SContainmentLink BUILD_LAYOUT_CONTAINER_CHILDREN =
            child(LANG_BUILD, 4701820937132344003L, 7389400916848037006L, "children");
    private static final SConcept BUILD_LAYOUT =
            concept(LANG_BUILD, 5617550519002745364L, "jetbrains.mps.build.structure.BuildLayout");
    private static final SConcept BUILD_NAMED_LAYOUT =
            concept(LANG_BUILD, 3542413272732529456L, "jetbrains.mps.build.structure.BuildNamedLayout");
    private static final SConcept BUILD_LAYOUT_FILE =
            concept(LANG_BUILD, 9126048691955220717L, "jetbrains.mps.build.structure.BuildLayout_File");
    private static final SContainmentLink BUILD_LAYOUT_FILE_PATH =
            child(LANG_BUILD, 9126048691955220717L, 9126048691955220762L, "path");
    private static final SConcept BUILD_LAYOUT_FILES =
            concept(LANG_BUILD, 2750015747481074431L, "jetbrains.mps.build.structure.BuildLayout_Files");
    private static final SContainmentLink BUILD_LAYOUT_FILES_PATH =
            child(LANG_BUILD, 2750015747481074431L, 2750015747481074432L, "path");
    private static final SContainmentLink BUILD_LAYOUT_FILES_PARAMETERS =
            child(LANG_BUILD, 2750015747481074431L, 2750015747481074433L, "parameters");
    private static final SConcept BUILD_LAYOUT_COPY =
            concept(LANG_BUILD, 5248329904287857081L, "jetbrains.mps.build.structure.BuildLayout_Copy");
    private static final SConcept BUILD_LAYOUT_CUSTOM_COPY =
            concept(LANG_BUILD, 9184644532456495794L, "jetbrains.mps.build.structure.BuildLayout_CustomCopy");
    private static final SContainmentLink BUILD_LAYOUT_ABSTRACT_COPY_FILESET =
            child(LANG_BUILD, 9184644532456496017L, 5248329904287857082L, "fileset");

    private static final Set<SAbstractConcept> BUILD_LAYOUT_CONTAINERS = Set.of(
            BUILD_LAYOUT,
            BUILD_NAMED_LAYOUT,
            concept(LANG_BUILD, 7389400916848036984L, "jetbrains.mps.build.structure.BuildLayout_Folder"),
            concept(LANG_BUILD, 7389400916848050071L, "jetbrains.mps.build.structure.BuildLayout_Zip"),
            concept(LANG_BUILD, 7389400916848050074L, "jetbrains.mps.build.structure.BuildLayout_Jar"),
            concept(LANG_BUILD, 8577651205286814211L, "jetbrains.mps.build.structure.BuildLayout_Tar"),
            concept(LANG_BUILD, 6967233722066057020L, "jetbrains.mps.build.structure.BuildLayout_War"),
            concept(LANG_BUILD, 7801138212747054656L, "jetbrains.mps.build.structure.BuildLayout_Filemode"),
            concept(LANG_BUILD, 2913098736709313156L, "jetbrains.mps.build.structure.BuildLayout_TransparentContainer"),
            concept(LANG_BUILD, 2913098736709465755L, "jetbrains.mps.build.structure.BuildLayout_ExportAsJavaLibrary"),
            concept(LANG_BUILD_MPS, 6592112598314498926L, "jetbrains.mps.build.mps.structure.BuildMpsLayout_Plugin"),
            concept(
                    LANG_BUILD_MPS,
                    2105528055260548241L,
                    "jetbrains.mps.build.mps.structure.BuildMpsLayout_FolderWithSources"),
            concept(
                    LANG_BUILD_MPS,
                    3335207478148059730L,
                    "jetbrains.mps.build.mps.structure.BuildMpsLayout_ModuleJarContent"));

    private static final Set<SAbstractConcept> BUILD_LAYOUT_NO_FILE_INPUT_NODES = Set.of(
            concept(LANG_BUILD, 841011766565753074L, "jetbrains.mps.build.structure.BuildLayout_Import"),
            concept(LANG_BUILD, 5610619299013057363L, "jetbrains.mps.build.structure.BuildLayout_ImportContent"),
            concept(LANG_BUILD, 7753544965996647428L, "jetbrains.mps.build.structure.BuildLayout_FilesOf"),
            concept(LANG_BUILD, 2591537044435828004L, "jetbrains.mps.build.structure.BuildLayout_CompileOutputOf"),
            concept(LANG_BUILD, 202934866059043946L, "jetbrains.mps.build.structure.BuildLayout_EchoProperties"),
            concept(LANG_BUILD, 7655580649838832276L, "jetbrains.mps.build.structure.BuildLayout_EchoXml"),
            concept(LANG_BUILD, 1251221292903960366L, "jetbrains.mps.build.structure.BuildLayout_JarManifest"),
            concept(LANG_BUILD, 9126048691954557131L, "jetbrains.mps.build.structure.BuildLayout_Comment"),
            concept(LANG_BUILD, 7181125477683370806L, "jetbrains.mps.build.structure.BuildLayout_FileStub"),
            concept(
                    LANG_BUILD_MPS,
                    1692280246134781712L,
                    "jetbrains.mps.build.mps.structure.BuildMpsLayout_ModuleSources"),
            concept(
                    LANG_BUILD_MPS, 7655580649838764660L, "jetbrains.mps.build.mps.structure.BuildMpsLayout_ModuleXml"),
            concept(
                    LANG_BUILD_MPS,
                    6592112598314795900L,
                    "jetbrains.mps.build.mps.structure.BuildMpsLayout_PluginDescriptor"),
            concept(LANG_BUILD_MPS, 3535927011722257946L, "jetbrains.mps.build.mps.structure.BuildMpsLayout_Manifest"),
            concept(LANG_BUILD_MPS, 6818892319992984815L, "jetbrains.mps.build.mps.structure.BuildMps_TipsPackage"));

    private static final SConcept BUILD_MPS_LAYOUT_MODULE_JARS =
            concept(LANG_BUILD_MPS, 1265949165890536423L, "jetbrains.mps.build.mps.structure.BuildMpsLayout_ModuleJars");
    private static final SContainmentLink BUILD_MPS_LAYOUT_MODULE_JARS_DEPLOYED_JAR =
            child(LANG_BUILD_MPS, 1265949165890536423L, 3335207478148056905L, "deployedJar");
    private static final SContainmentLink BUILD_MPS_LAYOUT_MODULE_JARS_SOURCE_JAR =
            child(LANG_BUILD_MPS, 1265949165890536423L, 3335207478148060176L, "sourceJar");

    private static final SConcept BUILD_SOURCE_JAVA_MODULE =
            concept(LANG_BUILD, 7389400916848073784L, "jetbrains.mps.build.structure.BuildSource_JavaModule");
    private static final SContainmentLink BUILD_SOURCE_JAVA_MODULE_SOURCES =
            child(LANG_BUILD, 7389400916848073784L, 7389400916848073826L, "sources");
    private static final SContainmentLink BUILD_SOURCE_JAVA_MODULE_DEPENDENCIES =
            child(LANG_BUILD, 7389400916848073784L, 2754769020641646251L, "dependencies");
    private static final SConcept BUILD_SOURCE_JAVA_CONTENT_ROOT =
            concept(LANG_BUILD, 7389400916848073810L, "jetbrains.mps.build.structure.BuildSource_JavaContentRoot");
    private static final SContainmentLink BUILD_SOURCE_JAVA_CONTENT_ROOT_BASE_PATH =
            child(LANG_BUILD, 7389400916848073810L, 7389400916848073811L, "basePath");
    private static final SContainmentLink BUILD_SOURCE_JAVA_CONTENT_ROOT_FOLDERS =
            child(LANG_BUILD, 7389400916848073810L, 2754769020641429197L, "folders");
    private static final SConcept BUILD_SOURCE_JAVA_CONTENT_FOLDER =
            concept(LANG_BUILD, 2754769020641429190L, "jetbrains.mps.build.structure.BuildSource_JavaContentFolder");
    private static final SProperty BUILD_SOURCE_JAVA_CONTENT_FOLDER_KIND =
            prop(LANG_BUILD, 2754769020641429190L, 5248329904288265467L, "kind");
    private static final SProperty BUILD_SOURCE_JAVA_CONTENT_FOLDER_RELATIVE_PATH =
            prop(LANG_BUILD, 2754769020641429190L, 2754769020641429191L, "relativePath");
    private static final SConcept BUILD_SOURCE_JAVA_FILES =
            concept(LANG_BUILD, 1500819558096177282L, "jetbrains.mps.build.structure.BuildSource_JavaFiles");
    private static final SContainmentLink BUILD_SOURCE_JAVA_FILES_RESSET =
            child(LANG_BUILD, 1500819558096177282L, 1500819558096177283L, "resset");
    private static final SConcept BUILD_SOURCE_JAVA_RESOURCES =
            concept(LANG_BUILD, 1659807394254684269L, "jetbrains.mps.build.structure.BuildSource_JavaResources");
    private static final SContainmentLink BUILD_SOURCE_JAVA_RESOURCES_FILESET =
            child(LANG_BUILD, 1659807394254684269L, 1659807394254684272L, "fileset");
    private static final SConcept BUILD_SOURCE_JAVA_DEPENDENCY_JAR =
            concept(LANG_BUILD, 3717132724152589376L, "jetbrains.mps.build.structure.BuildSource_JavaDependencyJar");
    private static final SContainmentLink BUILD_SOURCE_JAVA_DEPENDENCY_JAR_JAR =
            child(LANG_BUILD, 3717132724152589376L, 3717132724152589377L, "jar");
    private static final Set<SAbstractConcept> BUILD_SOURCE_JAVA_NO_FILE_DEPS = Set.of(
            concept(LANG_BUILD, 2754769020641646247L, "jetbrains.mps.build.structure.BuildSource_JavaDependencyModule"),
            concept(
                    LANG_BUILD,
                    4993211115183250894L,
                    "jetbrains.mps.build.structure.BuildSource_JavaDependencyLibrary"),
            concept(
                    LANG_BUILD,
                    6859736767834557908L,
                    "jetbrains.mps.build.structure.BuildSource_JavaDependencyExternalJar"),
            concept(
                    LANG_BUILD,
                    342830306171203038L,
                    "jetbrains.mps.build.structure.BuildSource_JavaDependencyExternalJarInFolder"));
    private static final SConcept BUILD_SOURCE_JAVA_LIBRARY =
            concept(LANG_BUILD, 6057319140845467763L, "jetbrains.mps.build.structure.BuildSource_JavaLibrary");
    private static final SContainmentLink BUILD_SOURCE_JAVA_LIBRARY_ELEMENTS =
            child(LANG_BUILD, 6057319140845467763L, 6057319140845478673L, "elements");
    private static final SConcept BUILD_SOURCE_JAVA_LIBRARY_CP =
            concept(LANG_BUILD, 3717132724152913083L, "jetbrains.mps.build.structure.BuildSource_JavaLibraryCP");
    private static final SContainmentLink BUILD_SOURCE_JAVA_LIBRARY_CP_CLASSPATH =
            child(LANG_BUILD, 3717132724152913083L, 3717132724152913085L, "classpath");
    private static final SConcept BUILD_SOURCE_JAVA_JAR =
            concept(LANG_BUILD, 1258644073388922138L, "jetbrains.mps.build.structure.BuildSource_JavaJar");
    private static final SContainmentLink BUILD_SOURCE_JAVA_JAR_PATH =
            child(LANG_BUILD, 1258644073388922138L, 3717132724152837090L, "path");
    private static final SContainmentLink BUILD_SOURCE_JAVA_JAR_CUSTOM_LOCATION =
            child(LANG_BUILD, 1258644073388922138L, 8706695667516275782L, "customLocation");
    private static final SConcept BUILD_SOURCE_JAVA_JARS =
            concept(LANG_BUILD, 3717132724153084007L, "jetbrains.mps.build.structure.BuildSource_JavaJars");
    private static final SContainmentLink BUILD_SOURCE_JAVA_JARS_JARS =
            child(LANG_BUILD, 3717132724153084007L, 3717132724153084009L, "jars");
    private static final SConcept BUILD_SOURCE_JAVA_CLASS_FOLDER =
            concept(LANG_BUILD, 1258644073389103449L, "jetbrains.mps.build.structure.BuildSource_JavaClassFolder");
    private static final SContainmentLink BUILD_SOURCE_JAVA_CLASS_FOLDER_DIR =
            child(LANG_BUILD, 1258644073389103449L, 3717132724152837184L, "dir");
    private static final Set<SAbstractConcept> BUILD_SOURCE_JAVA_EXTERNAL_CP = Set.of(
            concept(
                    LANG_BUILD, 5610619299014446503L, "jetbrains.mps.build.structure.BuildSource_JavaLibraryExternalJar"),
            concept(
                    LANG_BUILD,
                    5610619299014531832L,
                    "jetbrains.mps.build.structure.BuildSource_JavaLibraryExternalJarFolder"));

    private static final SConcept BUILD_MPS_ASPECT =
            concept(LANG_BUILD_MPS, 6503355885715333289L, "jetbrains.mps.build.mps.structure.BuildMpsAspect");
    private static final SContainmentLink BUILD_MPS_MODULE_SOURCES =
            child(LANG_BUILD_MPS, 5253498789149381388L, 5253498789149547825L, "sources");
    private static final SContainmentLink BUILD_MPS_MODULE_DEPENDENCIES =
            child(LANG_BUILD_MPS, 5253498789149381388L, 5253498789149547704L, "dependencies");
    private static final SContainmentLink BUILD_MPS_MODULE_OUTPUT =
            child(LANG_BUILD_MPS, 5253498789149381388L, 4571516170014976861L, "output");

    private static final SConcept BUILD_MPS_MODULE_RESOURCES =
            concept(LANG_BUILD_MPS, 763829979718664966L, "jetbrains.mps.build.mps.structure.BuildMps_ModuleResources");
    private static final SContainmentLink BUILD_MPS_MODULE_RESOURCES_FILES =
            child(LANG_BUILD_MPS, 763829979718664966L, 763829979718664967L, "files");
    private static final SConcept BUILD_MPS_MODULE_JAVA_SOURCE = concept(
            LANG_BUILD_MPS, 5253498789149588970L, "jetbrains.mps.build.mps.structure.BuildMps_ModuleJavaSource");
    private static final SContainmentLink BUILD_MPS_MODULE_JAVA_SOURCE_FOLDER =
            child(LANG_BUILD_MPS, 5253498789149588970L, 5253498789149588972L, "folder");
    private static final SConcept BUILD_MPS_MODULE_TEST_SOURCE = concept(
            LANG_BUILD_MPS, 2389279258782627672L, "jetbrains.mps.build.mps.structure.BuildMps_ModuleTestSource");
    private static final SContainmentLink BUILD_MPS_MODULE_TEST_SOURCE_FOLDER =
            child(LANG_BUILD_MPS, 2389279258782627672L, 2389279258782632528L, "folder");
    private static final SConcept BUILD_MPS_MODULE_DOC =
            concept(LANG_BUILD_MPS, 1790035444494658477L, "jetbrains.mps.build.mps.structure.BuildMps_ModuleDoc");
    private static final SContainmentLink BUILD_MPS_MODULE_DOC_FILES =
            child(LANG_BUILD_MPS, 1790035444494658477L, 1790035444494658667L, "files");
    private static final SConcept BUILD_MPS_MODULE_MODEL_ROOT =
            concept(LANG_BUILD_MPS, 4278635856200817744L, "jetbrains.mps.build.mps.structure.BuildMps_ModuleModelRoot");
    private static final SContainmentLink BUILD_MPS_MODULE_MODEL_ROOT_LOCATION =
            child(LANG_BUILD_MPS, 4278635856200817744L, 8137134783396676835L, "location");
    private static final SConcept BUILD_MPS_EXTRACTED_MODULE_DEPENDENCY = concept(
            LANG_BUILD_MPS, 7259033139236285166L, "jetbrains.mps.build.mps.structure.BuildMps_ExtractedModuleDependency");
    private static final SContainmentLink BUILD_MPS_EXTRACTED_MODULE_DEPENDENCY_DEP =
            child(LANG_BUILD_MPS, 7259033139236285166L, 7259033139236285167L, "dependency");
    private static final SConcept BUILD_MPS_MODULE_DEPENDENCY_JAR = concept(
            LANG_BUILD_MPS, 4278635856200826393L, "jetbrains.mps.build.mps.structure.BuildMps_ModuleDependencyJar");
    private static final SContainmentLink BUILD_MPS_MODULE_DEPENDENCY_JAR_PATH =
            child(LANG_BUILD_MPS, 4278635856200826393L, 4278635856200826394L, "path");
    private static final SContainmentLink BUILD_MPS_MODULE_DEPENDENCY_JAR_CUSTOM_LOCATION =
            child(LANG_BUILD_MPS, 4278635856200826393L, 2798275735916344703L, "customLocation");
    private static final Set<SAbstractConcept> BUILD_MPS_NO_FILE_MODULE_DEPS = Set.of(
            concept(
                    LANG_BUILD_MPS,
                    5253498789149585690L,
                    "jetbrains.mps.build.mps.structure.BuildMps_ModuleDependencyOnModule"),
            concept(
                    LANG_BUILD_MPS,
                    322010710376037449L,
                    "jetbrains.mps.build.mps.structure.BuildMps_ModuleDependencyOnDevKit"),
            concept(
                    LANG_BUILD_MPS,
                    3189788309731928315L,
                    "jetbrains.mps.build.mps.structure.BuildMps_ModuleDependencyOnJavaModule"),
            concept(
                    LANG_BUILD_MPS,
                    4278635856200794926L,
                    "jetbrains.mps.build.mps.structure.BuildMps_ModuleDependencyExtendLanguage"),
            concept(
                    LANG_BUILD_MPS,
                    3189788309731922642L,
                    "jetbrains.mps.build.mps.structure.BuildMps_ModuleDependencyUseLanguage"),
            concept(
                    LANG_BUILD_MPS,
                    8971171305100238972L,
                    "jetbrains.mps.build.mps.structure.BuildMps_ModuleDependencyTargetLanguage"));

    private static final SConcept BUILD_MPS_IDEA_PLUGIN =
            concept(LANG_BUILD_MPS, 6592112598314498932L, "jetbrains.mps.build.mps.structure.BuildMps_IdeaPlugin");
    private static final SContainmentLink BUILD_MPS_IDEA_PLUGIN_PLUGIN_XML =
            child(LANG_BUILD_MPS, 6592112598314498932L, 1238980147629899306L, "pluginXml");
    private static final SConcept BUILD_MPS_BRANDING =
            concept(LANG_BUILD_MPS, 7753544965996377997L, "jetbrains.mps.build.mps.structure.BuildMps_Branding");
    private static final SConcept BUILD_MPS_TIPS =
            concept(LANG_BUILD_MPS, 8174907532628842428L, "jetbrains.mps.build.mps.structure.BuildMps_Tips");
    private static final SContainmentLink BUILD_MPS_TIPS_IMPORTS =
            child(LANG_BUILD_MPS, 8174907532628842428L, 8174907532631382423L, "imports");
    private static final SConcept BUILD_MPS_TIPS_DIR =
            concept(LANG_BUILD_MPS, 8174907532631605600L, "jetbrains.mps.build.mps.structure.BuildMps_TipsDir");
    private static final SContainmentLink BUILD_MPS_TIPS_DIR_PATH =
            child(LANG_BUILD_MPS, 8174907532631605600L, 5102190059026414892L, "path");
    private static final SConcept BUILD_MPS_TIPS_MPS =
            concept(LANG_BUILD_MPS, 8174907532631382425L, "jetbrains.mps.build.mps.structure.BuildMps_TipsMps");
    private static final SConcept BUILD_MPS_TIPS_SOLUTION =
            concept(LANG_BUILD_MPS, 8174907532632110020L, "jetbrains.mps.build.mps.structure.BuildMps_TipsSolution");

    private static final SConcept BUILD_ASPECT_MPS_TEST_MODULES = concept(
            LANG_BUILD_MPS_TESTS,
            4560297596904469357L,
            "jetbrains.mps.build.mps.tests.structure.BuildAspect_MpsTestModules");
    private static final SContainmentLink BUILD_ASPECT_MPS_TEST_MODULES_OPTIONS =
            child(LANG_BUILD_MPS_TESTS, 4560297596904469357L, 6593674873639474544L, "options");
    private static final SContainmentLink TEST_OPTIONS_REPORTS_DIR =
            child(LANG_BUILD_MPS_TESTS, 6593674873639474400L, 8658160622849806934L, "reportsDir");
    private static final SContainmentLink TEST_OPTIONS_OPEN_TEST_REPORT =
            child(LANG_BUILD_MPS_TESTS, 6593674873639474400L, 5794342746865473745L, "openTestReport");

    @FunctionalInterface
    interface PathDecoder {
        PathSpec decode(SNode pathNode);
    }

    private final Path baseRelative;
    private final PathDecoder pathDecoder;
    private final List<BuildInputDeps> buildInputs = new ArrayList<>();
    private final List<BuildTestReportDeps> testReports = new ArrayList<>();
    private final Set<String> unknownConcepts = new LinkedHashSet<>();

    BuildProjectDetailsExtractor(Path baseRelative, PathDecoder pathDecoder) {
        this.baseRelative = baseRelative;
        this.pathDecoder = pathDecoder;
    }

    List<BuildInputDeps> buildInputs() {
        return buildInputs;
    }

    List<BuildTestReportDeps> testReports() {
        return testReports;
    }

    List<String> unknownConcepts() {
        return List.copyOf(unknownConcepts);
    }

    void recordUnknownConcept(SNode node) {
        SAbstractConcept concept = node.getConcept();
        String languageName = concept.getLanguage().getQualifiedName();
        String shortName = concept.getName();
        unknownConcepts.add(languageName.isEmpty() ? shortName : languageName + ".structure." + shortName);
    }

    void readNonFolderMacro(SNode macro) {
        if (!BUILD_VARIABLE_MACRO.equals(macro.getConcept())) {
            recordUnknownConcept(macro);
            return;
        }
        SNode initialValue = firstChild(macro, BUILD_VARIABLE_MACRO_INITIAL_VALUE);
        if (initialValue == null) {
            return;
        }
        SAbstractConcept initConcept = initialValue.getConcept();
        if (BUILD_VARIABLE_MACRO_INIT_WITH_FILE_CONTENT.equals(initConcept)) {
            SNode fileName = firstChild(initialValue, BUILD_VARIABLE_MACRO_INIT_WITH_FILE_CONTENT_FILE_NAME);
            if (fileName != null) {
                addPathAsSingleFile(fileName);
            }
        } else if (BUILD_VARIABLE_MACRO_INIT_WITH_VALUE_FROM_FILE.equals(initConcept)) {
            SNode fileName = firstChild(initialValue, BUILD_VARIABLE_MACRO_INIT_WITH_VALUE_FROM_FILE_FILE_NAME);
            if (fileName != null) {
                addPathAsSingleFile(fileName);
            }
        } else if (!BUILD_VARIABLE_MACRO_NO_FILE_INITS.contains(initConcept)) {
            recordUnknownConcept(initialValue);
        }
    }

    void readNonModulePart(SNode part) {
        SAbstractConcept concept = part.getConcept();
        if (BUILD_MPS_IDEA_PLUGIN.equals(concept)) {
            SNode pluginXml = firstChild(part, BUILD_MPS_IDEA_PLUGIN_PLUGIN_XML);
            if (pluginXml != null) {
                addPathAsSingleFile(pluginXml);
            }
        } else if (BUILD_SOURCE_JAVA_MODULE.equals(concept)) {
            readJavaModule(part);
        } else if (BUILD_SOURCE_JAVA_LIBRARY.equals(concept)) {
            readJavaLibrary(part);
        } else if (BUILD_MPS_BRANDING.equals(concept)) {
            readBranding(part);
        } else if (BUILD_MPS_TIPS.equals(concept)) {
            readTips(part);
        } else {
            recordUnknownConcept(part);
        }
    }

    void readModuleContents(SNode module, boolean useMakeTask) {
        for (SNode source : children(module, BUILD_MPS_MODULE_SOURCES)) {
            SAbstractConcept concept = source.getConcept();
            if (BUILD_MPS_MODULE_RESOURCES.equals(concept)) {
                readInputResourceSetChild(firstChild(source, BUILD_MPS_MODULE_RESOURCES_FILES));
            } else if (BUILD_MPS_MODULE_JAVA_SOURCE.equals(concept)) {
                readInputResourceSetChild(firstChild(source, BUILD_MPS_MODULE_JAVA_SOURCE_FOLDER));
            } else if (BUILD_MPS_MODULE_TEST_SOURCE.equals(concept)) {
                readInputResourceSetChild(firstChild(source, BUILD_MPS_MODULE_TEST_SOURCE_FOLDER));
            } else if (BUILD_MPS_MODULE_DOC.equals(concept)) {
                readInputResourceSetChild(firstChild(source, BUILD_MPS_MODULE_DOC_FILES));
            } else if (BUILD_MPS_MODULE_MODEL_ROOT.equals(concept)) {
                for (SNode location : children(source, BUILD_MPS_MODULE_MODEL_ROOT_LOCATION)) {
                    readInputResourceSetChild(location);
                }
            } else {
                recordUnknownConcept(source);
            }
        }
        for (SNode dep : children(module, BUILD_MPS_MODULE_DEPENDENCIES)) {
            readModuleDependency(dep);
        }
        if (useMakeTask) {
            SNode output = firstChild(module, BUILD_MPS_MODULE_OUTPUT);
            if (output != null) {
                addPathAsFileset(output, List.of(), List.of());
            }
        }
    }

    void readLayoutNode(SNode node) {
        SAbstractConcept concept = node.getConcept();
        if (BUILD_LAYOUT_CONTAINERS.contains(concept)) {
            for (SNode childNode : children(node, BUILD_LAYOUT_CONTAINER_CHILDREN)) {
                readLayoutNode(childNode);
            }
        } else if (BUILD_LAYOUT_FILE.equals(concept)) {
            SNode path = firstChild(node, BUILD_LAYOUT_FILE_PATH);
            if (path != null) {
                addPathAsSingleFile(path);
            }
        } else if (BUILD_LAYOUT_FILES.equals(concept)) {
            addFileset(node, BUILD_LAYOUT_FILES_PATH, BUILD_LAYOUT_FILES_PARAMETERS, false);
        } else if (BUILD_LAYOUT_COPY.equals(concept) || BUILD_LAYOUT_CUSTOM_COPY.equals(concept)) {
            readInputResourceSetChild(firstChild(node, BUILD_LAYOUT_ABSTRACT_COPY_FILESET));
        } else if (BUILD_MPS_LAYOUT_MODULE_JARS.equals(concept)) {
            SNode deployedJar = firstChild(node, BUILD_MPS_LAYOUT_MODULE_JARS_DEPLOYED_JAR);
            if (deployedJar != null) {
                readLayoutNode(deployedJar);
            }
            SNode sourceJar = firstChild(node, BUILD_MPS_LAYOUT_MODULE_JARS_SOURCE_JAR);
            if (sourceJar != null) {
                readLayoutNode(sourceJar);
            }
        } else if (!BUILD_LAYOUT_NO_FILE_INPUT_NODES.contains(concept)) {
            recordUnknownConcept(node);
        }
    }

    void readAspect(SNode aspect) {
        SAbstractConcept concept = aspect.getConcept();
        if (BUILD_ASPECT_MPS_TEST_MODULES.equals(concept)) {
            readTestModulesAspect(aspect);
        } else if (BUILD_NAMED_LAYOUT.equals(concept)) {
            readLayoutNode(aspect);
        } else if (!BUILD_MPS_ASPECT.equals(concept)) {
            recordUnknownConcept(aspect);
        }
    }

    private void readModuleDependency(SNode dep) {
        SAbstractConcept concept = dep.getConcept();
        if (BUILD_MPS_EXTRACTED_MODULE_DEPENDENCY.equals(concept)) {
            SNode inner = firstChild(dep, BUILD_MPS_EXTRACTED_MODULE_DEPENDENCY_DEP);
            if (inner != null) {
                readModuleDependency(inner);
            }
        } else if (BUILD_MPS_MODULE_DEPENDENCY_JAR.equals(concept)) {
            if (firstChild(dep, BUILD_MPS_MODULE_DEPENDENCY_JAR_CUSTOM_LOCATION) == null) {
                SNode path = firstChild(dep, BUILD_MPS_MODULE_DEPENDENCY_JAR_PATH);
                if (path != null) {
                    addPathAsSingleFile(path);
                }
            }
        } else if (!BUILD_MPS_NO_FILE_MODULE_DEPS.contains(concept)) {
            recordUnknownConcept(dep);
        }
    }

    private void readJavaModule(SNode javaModule) {
        for (SNode source : children(javaModule, BUILD_SOURCE_JAVA_MODULE_SOURCES)) {
            SAbstractConcept concept = source.getConcept();
            if (BUILD_SOURCE_JAVA_CONTENT_ROOT.equals(concept)) {
                readJavaContentRoot(source);
            } else if (BUILD_SOURCE_JAVA_FILES.equals(concept)) {
                readInputResourceSetChild(firstChild(source, BUILD_SOURCE_JAVA_FILES_RESSET));
            } else if (BUILD_SOURCE_JAVA_RESOURCES.equals(concept)) {
                readInputResourceSetChild(firstChild(source, BUILD_SOURCE_JAVA_RESOURCES_FILESET));
            } else {
                recordUnknownConcept(source);
            }
        }
        for (SNode dep : children(javaModule, BUILD_SOURCE_JAVA_MODULE_DEPENDENCIES)) {
            SAbstractConcept concept = dep.getConcept();
            if (BUILD_SOURCE_JAVA_DEPENDENCY_JAR.equals(concept)) {
                SNode jar = firstChild(dep, BUILD_SOURCE_JAVA_DEPENDENCY_JAR_JAR);
                if (jar != null) {
                    readJavaCp(jar);
                }
            } else if (!BUILD_SOURCE_JAVA_NO_FILE_DEPS.contains(concept)) {
                recordUnknownConcept(dep);
            }
        }
    }

    private void readJavaContentRoot(SNode contentRoot) {
        SNode basePath = firstChild(contentRoot, BUILD_SOURCE_JAVA_CONTENT_ROOT_BASE_PATH);
        PathSpec baseSpec = basePath == null ? null : decodePathOrRecordUnknown(basePath);
        if (baseSpec == null) {
            return;
        }
        List<SNode> folders = children(contentRoot, BUILD_SOURCE_JAVA_CONTENT_ROOT_FOLDERS);
        if (folders.isEmpty()) {
            buildInputs.add(new BuildInputDeps.Fileset(baseSpec, List.of(), List.of()));
            return;
        }
        List<String> includedFolders = new ArrayList<>();
        List<String> excludedFolders = new ArrayList<>();
        for (SNode folder : folders) {
            if (!BUILD_SOURCE_JAVA_CONTENT_FOLDER.equals(folder.getConcept())) {
                recordUnknownConcept(folder);
                continue;
            }
            String rel = normalizeRelativeFolder(
                    Objects.requireNonNullElse(property(folder, BUILD_SOURCE_JAVA_CONTENT_FOLDER_RELATIVE_PATH), ""));
            String kind = property(folder, BUILD_SOURCE_JAVA_CONTENT_FOLDER_KIND);
            if (kind != null && kind.toLowerCase(Locale.ROOT).endsWith("excluded")) {
                if (!rel.isEmpty()) {
                    excludedFolders.add(rel);
                }
            } else {
                includedFolders.add(rel);
            }
        }
        for (String rel : includedFolders) {
            List<String> excludes = excludesWithin(rel, excludedFolders);
            buildInputs.add(new BuildInputDeps.Fileset(baseSpec.resolve(rel), List.of(), excludes));
        }
    }

    private static String normalizeRelativeFolder(String raw) {
        String normalized = raw.replace('\\', '/').trim();
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return ".".equals(normalized) ? "" : normalized;
    }

    private static List<String> excludesWithin(String folder, List<String> excludedFolders) {
        List<String> excludes = new ArrayList<>();
        for (String excluded : excludedFolders) {
            if (folder.isEmpty()) {
                excludes.add(excluded + "/**");
            } else if (excluded.startsWith(folder + "/")) {
                excludes.add(excluded.substring(folder.length() + 1) + "/**");
            }
        }
        return excludes;
    }

    private void readJavaLibrary(SNode javaLibrary) {
        for (SNode element : children(javaLibrary, BUILD_SOURCE_JAVA_LIBRARY_ELEMENTS)) {
            if (BUILD_SOURCE_JAVA_LIBRARY_CP.equals(element.getConcept())) {
                SNode cp = firstChild(element, BUILD_SOURCE_JAVA_LIBRARY_CP_CLASSPATH);
                if (cp != null) {
                    readJavaCp(cp);
                }
            } else {
                recordUnknownConcept(element);
            }
        }
    }

    private void readJavaCp(SNode cp) {
        SAbstractConcept concept = cp.getConcept();
        if (BUILD_SOURCE_JAVA_JAR.equals(concept)) {
            if (firstChild(cp, BUILD_SOURCE_JAVA_JAR_CUSTOM_LOCATION) == null) {
                SNode path = firstChild(cp, BUILD_SOURCE_JAVA_JAR_PATH);
                if (path != null) {
                    addPathAsSingleFile(path);
                }
            }
        } else if (BUILD_SOURCE_JAVA_JARS.equals(concept)) {
            readInputResourceSetChild(firstChild(cp, BUILD_SOURCE_JAVA_JARS_JARS));
        } else if (BUILD_SOURCE_JAVA_CLASS_FOLDER.equals(concept)) {
            SNode dir = firstChild(cp, BUILD_SOURCE_JAVA_CLASS_FOLDER_DIR);
            if (dir != null) {
                addPathAsFileset(dir, List.of(), List.of());
            }
        } else if (BUILD_SOURCE_JAVA_FILES.equals(concept)) {
            readInputResourceSetChild(firstChild(cp, BUILD_SOURCE_JAVA_FILES_RESSET));
        } else if (!BUILD_SOURCE_JAVA_EXTERNAL_CP.contains(concept)) {
            recordUnknownConcept(cp);
        }
    }

    private void readBranding(SNode branding) {
        for (SNode childNode : branding.getChildren()) {
            SAbstractConcept concept = childNode.getConcept();
            if (isStandardPathConcept(concept) || BUILD_SOURCE_ARCHIVE_RELATIVE_PATH.equals(concept)) {
                addPathAsSingleFile(childNode);
            }
        }
    }

    private void readTips(SNode tips) {
        for (SNode imp : children(tips, BUILD_MPS_TIPS_IMPORTS)) {
            SAbstractConcept concept = imp.getConcept();
            if (BUILD_MPS_TIPS_DIR.equals(concept)) {
                SNode path = firstChild(imp, BUILD_MPS_TIPS_DIR_PATH);
                if (path != null) {
                    addPathAsFileset(path, List.of(), List.of());
                }
            } else if (!BUILD_MPS_TIPS_MPS.equals(concept) && !BUILD_MPS_TIPS_SOLUTION.equals(concept)) {
                recordUnknownConcept(imp);
            }
        }
    }

    private void readTestModulesAspect(SNode aspect) {
        SNode options = firstChild(aspect, BUILD_ASPECT_MPS_TEST_MODULES_OPTIONS);
        PathSpec reportsDir = new PathSpec.Relative(PathSpec.normalizeRelative(baseRelative));
        OpenTestReportMode openTestReport = OpenTestReportMode.LEGACY;
        if (options != null) {
            SNode reportsDirNode = firstChild(options, TEST_OPTIONS_REPORTS_DIR);
            if (reportsDirNode != null) {
                PathSpec decoded = decodePathOrRecordUnknown(reportsDirNode);
                if (decoded == null) {
                    return;
                }
                reportsDir = decoded;
            }
            SNode openTestReportNode = firstChild(options, TEST_OPTIONS_OPEN_TEST_REPORT);
            if (openTestReportNode != null) {
                openTestReport = readOpenTestReportMode(openTestReportNode);
            }
        }
        testReports.add(new BuildTestReportDeps(reportsDir, openTestReport));
    }

    private static OpenTestReportMode readOpenTestReportMode(SNode buildString) {
        StringBuilder text = new StringBuilder();
        for (SNode part : children(buildString, BUILD_STRING_PARTS)) {
            SAbstractConcept concept = part.getConcept();
            if (BUILD_VAR_REF_STRING_PART.equals(concept)) {
                return OpenTestReportMode.DYNAMIC;
            } else if (BUILD_TEXT_STRING_PART.equals(concept)) {
                String value = property(part, BUILD_TEXT_STRING_PART_TEXT);
                if (value != null) {
                    text.append(value);
                }
            } else {
                return OpenTestReportMode.DYNAMIC;
            }
        }
        String literal = text.toString().trim();
        if (literal.contains("${")) {
            return OpenTestReportMode.DYNAMIC;
        }
        return Boolean.parseBoolean(literal) ? OpenTestReportMode.OPENTEST : OpenTestReportMode.LEGACY;
    }

    private void readInputResourceSetChild(@Nullable SNode resourceSet) {
        if (resourceSet == null) {
            return;
        }
        SAbstractConcept concept = resourceSet.getConcept();
        if (BUILD_INPUT_FILES.equals(concept)) {
            addFileset(resourceSet, BUILD_INPUT_FILES_DIR, BUILD_INPUT_FILES_SELECTORS, true);
        } else if (BUILD_INPUT_SINGLE_FOLDER.equals(concept)) {
            SNode path = firstChild(resourceSet, BUILD_INPUT_SINGLE_FOLDER_PATH);
            if (path != null) {
                addPathAsFileset(path, List.of(), List.of());
            }
        } else if (BUILD_INPUT_FOLDERS.equals(concept)) {
            addFileset(resourceSet, BUILD_INPUT_FOLDERS_DIR, BUILD_INPUT_FOLDERS_SELECTORS, true);
        } else if (!tryReadInputSingleFile(resourceSet)) {
            recordUnknownConcept(resourceSet);
        }
    }

    private void addFileset(
            SNode node, SContainmentLink dirLink, SContainmentLink selectorsLink, boolean recordUnknownSelectors) {
        SNode dir = firstChild(node, dirLink);
        if (dir != null) {
            Selectors selectors = readSelectors(children(node, selectorsLink), recordUnknownSelectors);
            addPathAsFileset(dir, selectors.includes(), selectors.excludes());
        }
    }

    private boolean tryReadInputSingleFile(SNode node) {
        SAbstractConcept concept = node.getConcept();
        if (BUILD_INPUT_SINGLE_FILE.equals(concept)) {
            SNode path = firstChild(node, BUILD_INPUT_SINGLE_FILE_PATH);
            if (path != null) {
                addPathAsSingleFile(path);
            }
            return true;
        }
        if (BUILD_INPUT_SINGLE_FILE_ABSOLUTE_PATH.equals(concept)) {
            String path = property(node, BUILD_INPUT_SINGLE_FILE_ABSOLUTE_PATH_PATH);
            if (path != null && !path.isEmpty()) {
                buildInputs.add(new BuildInputDeps.SingleFile(new PathSpec.Relative(path)));
            }
            return true;
        }
        return false;
    }

    void addPathAsSingleFile(SNode pathNode) {
        addPath(pathNode, null);
    }

    private void addPathAsFileset(SNode pathNode, List<String> includes, List<String> excludes) {
        addPath(pathNode, new Selectors(includes, excludes));
    }

    /**
     * Resolves {@code pathNode} (unwrapping nested {@code BuildSourceArchiveRelativePath} to its archive file) and adds
     * a {@link BuildInputDeps.SingleFile} when {@code filesetSelectors} is null or an archive was unwrapped, or a
     * {@link BuildInputDeps.Fileset} otherwise.
     */
    private void addPath(SNode pathNode, @Nullable Selectors filesetSelectors) {
        SNode target = pathNode;
        boolean unwrappedArchive = false;
        while (BUILD_SOURCE_ARCHIVE_RELATIVE_PATH.equals(target.getConcept())) {
            SNode archivePath = firstChild(target, BUILD_SOURCE_ARCHIVE_RELATIVE_PATH_ARCHIVE);
            if (archivePath == null) {
                return;
            }
            target = archivePath;
            unwrappedArchive = true;
        }
        PathSpec spec = decodePathOrRecordUnknown(target);
        if (spec == null) {
            return;
        }
        if (filesetSelectors == null || unwrappedArchive) {
            buildInputs.add(new BuildInputDeps.SingleFile(spec));
        } else {
            buildInputs.add(new BuildInputDeps.Fileset(spec, filesetSelectors.includes(), filesetSelectors.excludes()));
        }
    }

    private @Nullable PathSpec decodePathOrRecordUnknown(SNode pathNode) {
        if (!isStandardPathConcept(pathNode.getConcept())) {
            recordUnknownConcept(pathNode);
            return null;
        }
        return pathDecoder.decode(pathNode);
    }

    private record Selectors(List<String> includes, List<String> excludes) {}

    private Selectors readSelectors(List<SNode> nodes, boolean recordUnknown) {
        List<String> includes = new ArrayList<>();
        List<String> excludes = new ArrayList<>();
        for (SNode node : nodes) {
            SAbstractConcept concept = node.getConcept();
            if (BUILD_FILE_INCLUDE_SELECTOR.equals(concept)) {
                addPattern(includes, property(node, BUILD_FILE_INCLUDE_SELECTOR_PATTERN));
            } else if (BUILD_FILE_EXCLUDE_SELECTOR.equals(concept)) {
                addPattern(excludes, property(node, BUILD_FILE_EXCLUDE_SELECTOR_PATTERN));
            } else if (BUILD_FILE_INCLUDES_SELECTOR.equals(concept)) {
                String raw = property(node, BUILD_FILE_INCLUDES_SELECTOR_PATTERN);
                if (raw != null) {
                    for (String part : raw.split("[,\\s]+", -1)) {
                        addPattern(includes, part);
                    }
                }
            } else if (recordUnknown) {
                recordUnknownConcept(node);
            }
        }
        return new Selectors(includes, excludes);
    }

    private static void addPattern(List<String> target, @Nullable String pattern) {
        if (pattern != null) {
            String trimmed = pattern.trim();
            if (!trimmed.isEmpty()) {
                target.add(trimmed);
            }
        }
    }
}
