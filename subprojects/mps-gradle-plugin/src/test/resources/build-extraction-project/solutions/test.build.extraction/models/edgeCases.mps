<?xml version="1.0" encoding="UTF-8"?>
<model ref="r:9a5b6c7d-0005-4000-8000-000000000005(test.build.extraction.edgeCases)">
  <persistence version="9" />
  <languages>
    <use id="798100da-4f0a-421a-b991-71f8c50ce5d2" name="jetbrains.mps.build" version="0" />
    <use id="0cf935df-4699-4e9c-a132-fa109541cba3" name="jetbrains.mps.build.mps" version="8" />
    <use id="3600cb0a-44dd-4a5b-9968-22924406419e" name="jetbrains.mps.build.mps.tests" version="1" />
  </languages>
  <imports />
  <registry>
    <language id="ceab5195-25ea-4f22-9b92-103b95ca8c0c" name="jetbrains.mps.lang.core">
      <concept id="1169194658468" name="jetbrains.mps.lang.core.structure.INamedConcept" flags="ng" index="nameC">
        <property id="1169194664001" name="name" index="nameP" />
      </concept>
    </language>
    <language id="798100da-4f0a-421a-b991-71f8c50ce5d2" name="jetbrains.mps.build">
      <concept id="5617550519002745363" name="jetbrains.mps.build.structure.BuildProject" flags="ng" index="bp">
        <property id="5204048710541015587" name="internalBaseDirectory" index="baseDir" />
        <child id="6647099934206700656" name="plugins" index="plugins" />
        <child id="5617550519002745378" name="macros" index="macros" />
        <child id="7389400916848080626" name="parts" index="parts" />
        <child id="5617550519002745372" name="layout" index="layout" />
        <child id="3542413272732620719" name="aspects" index="aspects" />
      </concept>
      <concept id="5617550519002745364" name="jetbrains.mps.build.structure.BuildLayout" flags="ng" index="bl" />
      <concept id="4701820937132344003" name="jetbrains.mps.build.structure.BuildLayout_Container" flags="ng" index="blc">
        <child id="7389400916848037006" name="children" index="blChildren" />
      </concept>
      <concept id="9126048691955220717" name="jetbrains.mps.build.structure.BuildLayout_File" flags="ng" index="blFile">
        <child id="9126048691955220762" name="path" index="blFilePath" />
      </concept>
      <concept id="5248329904287857081" name="jetbrains.mps.build.structure.BuildLayout_Copy" flags="ng" index="blCopy" />
      <concept id="9184644532456496017" name="jetbrains.mps.build.structure.BuildLayout_AbstractCopy" flags="ng" index="blAbsCopy">
        <child id="5248329904287857082" name="fileset" index="blCopyFileset" />
      </concept>
      <concept id="7389400916848136194" name="jetbrains.mps.build.structure.BuildFolderMacro" flags="ng" index="macro">
        <child id="7389400916848144618" name="defaultPath" index="macroDef" />
      </concept>
      <concept id="5481553824944787378" name="jetbrains.mps.build.structure.BuildSourceProjectRelativePath" flags="ng" index="projPath" />
      <concept id="7389400916848153117" name="jetbrains.mps.build.structure.BuildSourceMacroRelativePath" flags="ng" index="macroPath">
        <reference id="7389400916848153130" name="macro" index="macroRef" />
      </concept>
      <concept id="7321017245476976379" name="jetbrains.mps.build.structure.BuildRelativePath" flags="ng" index="relPath">
        <child id="7321017245477039051" name="compositePart" index="compPart" />
      </concept>
      <concept id="8618885170173601777" name="jetbrains.mps.build.structure.BuildCompositePath" flags="nn" index="comp">
        <property id="8618885170173601779" name="head" index="head" />
        <child id="8618885170173601778" name="tail" index="tail" />
      </concept>
      <concept id="5248329904287794596" name="jetbrains.mps.build.structure.BuildInputFiles" flags="ng" index="inFiles">
        <child id="5248329904287794598" name="dir" index="inFilesDir" />
        <child id="5248329904287794679" name="selectors" index="inFilesSel" />
      </concept>
      <concept id="2303926226081001727" name="jetbrains.mps.build.structure.BuildInputSingleFolder" flags="ng" index="inFolder">
        <child id="2303926226081001728" name="path" index="inFolderPath" />
      </concept>
      <concept id="7866279537988666687" name="jetbrains.mps.build.structure.BuildInputFolders" flags="ng" index="inFolders">
        <child id="7866279537988666690" name="dir" index="inFoldersDir" />
        <child id="7866279537988666691" name="selectors" index="inFoldersSel" />
      </concept>
      <concept id="8654221991637384182" name="jetbrains.mps.build.structure.BuildFileIncludesSelector" flags="ng" index="selIncludes">
        <property id="8654221991637384184" name="pattern" index="selIncludesPat" />
      </concept>
      <concept id="5248329904288051111" name="jetbrains.mps.build.structure.BuildFileExcludeSelector" flags="ng" index="selExclude">
        <property id="5248329904288051112" name="pattern" index="selExcludePat" />
      </concept>
      <concept id="4380385936562003279" name="jetbrains.mps.build.structure.BuildString" flags="ng" index="bstr">
        <child id="4903714810883783243" name="parts" index="bstrParts" />
      </concept>
      <concept id="4903714810883702019" name="jetbrains.mps.build.structure.BuildTextStringPart" flags="ng" index="btext">
        <property id="4903714810883755350" name="text" index="btextVal" />
      </concept>
      <concept id="4903714810883702017" name="jetbrains.mps.build.structure.BuildVarRefStringPart" flags="ng" index="bvar" />
    </language>
    <language id="0cf935df-4699-4e9c-a132-fa109541cba3" name="jetbrains.mps.build.mps">
      <concept id="868032131020265945" name="jetbrains.mps.build.mps.structure.BuildMPSPlugin" flags="ng" index="mpsPlugin">
        <property id="4571516170012626612" name="useMakeTask" index="useMakeTask" />
      </concept>
      <concept id="5253498789149381388" name="jetbrains.mps.build.mps.structure.BuildMps_Module" flags="ng" index="mpsMod">
        <child id="5253498789149547825" name="sources" index="modSources" />
        <child id="5253498789149547704" name="dependencies" index="modDeps" />
        <child id="4571516170014976861" name="output" index="modOut" />
      </concept>
      <concept id="322010710375871467" name="jetbrains.mps.build.mps.structure.BuildMps_AbstractModule" flags="ng" index="absMod">
        <property id="322010710375892619" name="uuid" index="modUuid" />
        <child id="322010710375956261" name="path" index="modPath" />
      </concept>
      <concept id="3189788309731840247" name="jetbrains.mps.build.mps.structure.BuildMps_Solution" flags="ng" index="mpsSol" />
      <concept id="5507251971038816436" name="jetbrains.mps.build.mps.structure.BuildMps_Generator" flags="ng" index="mpsGen" />
      <concept id="763829979718664966" name="jetbrains.mps.build.mps.structure.BuildMps_ModuleResources" flags="ng" index="modRes">
        <child id="763829979718664967" name="files" index="modResFiles" />
      </concept>
      <concept id="5253498789149588970" name="jetbrains.mps.build.mps.structure.BuildMps_ModuleJavaSource" flags="ng" index="modJava">
        <child id="5253498789149588972" name="folder" index="modJavaFolder" />
      </concept>
      <concept id="4278635856200817744" name="jetbrains.mps.build.mps.structure.BuildMps_ModuleModelRoot" flags="ng" index="modRoot">
        <child id="8137134783396676835" name="location" index="modRootLoc" />
      </concept>
      <concept id="4278635856200826393" name="jetbrains.mps.build.mps.structure.BuildMps_ModuleDependencyJar" flags="ng" index="modJar">
        <child id="4278635856200826394" name="path" index="modJarPath" />
        <child id="2798275735916344703" name="customLocation" index="modJarCustom" />
      </concept>
      <concept id="7655580649838764660" name="jetbrains.mps.build.mps.structure.BuildMpsLayout_ModuleXml" flags="ng" index="modXml" />
    </language>
    <language id="3600cb0a-44dd-4a5b-9968-22924406419e" name="jetbrains.mps.build.mps.tests">
      <concept id="4005526075820600484" name="jetbrains.mps.build.mps.tests.structure.BuildModuleTestsPlugin" flags="ng" index="testsPlugin" />
      <concept id="4560297596904469357" name="jetbrains.mps.build.mps.tests.structure.BuildAspect_MpsTestModules" flags="nn" index="testAspect">
        <child id="6593674873639474544" name="options" index="testOpts" />
      </concept>
      <concept id="6593674873639474400" name="jetbrains.mps.build.mps.tests.structure.BuildMps_TestModules_Options" flags="ng" index="testOptsC">
        <child id="8658160622849806934" name="reportsDir" index="reportsDir" />
        <child id="5794342746865473745" name="openTestReport" index="openReport" />
      </concept>
    </language>
    <language id="11111111-1111-1111-1111-111111111111" name="com.example.custom">
      <concept id="1001" name="com.example.custom.structure.CustomPlugin" flags="ng" index="cPlug">
        <child id="1009" name="inner" index="cInner" />
      </concept>
      <concept id="1002" name="com.example.custom.structure.CustomLayout" flags="ng" index="cLay">
        <child id="1009" name="inner" index="cInner2" />
      </concept>
      <concept id="1003" name="com.example.custom.structure.NestedUnknown" flags="ng" index="cNested" />
      <concept id="1004" name="com.example.custom.structure.CustomPath" flags="ng" index="cPath" />
      <concept id="1005" name="com.example.custom.structure.CustomMacro" flags="ng" index="cMacro" />
      <concept id="1006" name="com.example.custom.structure.CustomSelector" flags="ng" index="cSel" />
    </language>
  </registry>

  <node concept="bp" id="100">
    <property role="nameP" value="edgeUseMakeTask" />
    <property role="baseDir" value="../.." />
    <node concept="mpsPlugin" id="101" role="plugins">
      <property role="useMakeTask" value="true" />
    </node>
    <node concept="macro" id="102" role="macros">
      <property role="nameP" value="ext" />
      <node concept="projPath" id="103" role="macroDef">
        <node concept="comp" id="104" role="compPart">
          <property role="head" value="default-ext" />
        </node>
      </node>
    </node>
    <node concept="macro" id="105" role="macros">
      <property role="nameP" value="mps_home" />
    </node>
    <node concept="mpsSol" id="110" role="parts">
      <property role="nameP" value="my.sol" />
      <property role="modUuid" value="sol-edge-1" />
      <node concept="projPath" id="111" role="modPath">
        <node concept="comp" id="112" role="compPart">
          <property role="head" value="solutions" />
          <node concept="comp" id="113" role="tail">
            <property role="head" value="my.sol" />
            <node concept="comp" id="114" role="tail">
              <property role="head" value="my.sol.msd" />
            </node>
          </node>
        </node>
      </node>
      <node concept="modRes" id="115" role="modSources">
        <node concept="inFiles" id="116" role="modResFiles">
          <node concept="projPath" id="117" role="inFilesDir">
            <node concept="comp" id="118" role="compPart">
              <property role="head" value="solutions" />
              <node concept="comp" id="119" role="tail">
                <property role="head" value="my.sol" />
              </node>
            </node>
          </node>
          <node concept="selIncludes" id="120" role="inFilesSel">
            <property role="selIncludesPat" value="icons/**, res/*.txt extra/*.svg" />
          </node>
          <node concept="selExclude" id="121" role="inFilesSel">
            <property role="selExcludePat" value="**/*.tmp" />
          </node>
        </node>
      </node>
      <node concept="modRoot" id="122" role="modSources">
        <node concept="inFiles" id="123" role="modRootLoc">
          <node concept="projPath" id="124" role="inFilesDir">
            <node concept="comp" id="125" role="compPart">
              <property role="head" value="models1" />
            </node>
          </node>
        </node>
        <node concept="inFiles" id="126" role="modRootLoc">
          <node concept="projPath" id="127" role="inFilesDir">
            <node concept="comp" id="128" role="compPart">
              <property role="head" value="models2" />
            </node>
          </node>
        </node>
      </node>
      <node concept="modJava" id="129" role="modSources">
        <node concept="inFolder" id="130" role="modJavaFolder">
          <node concept="projPath" id="131" role="inFolderPath">
            <node concept="comp" id="132" role="compPart">
              <property role="head" value="src" />
            </node>
          </node>
        </node>
      </node>
      <node concept="modJar" id="133" role="modDeps">
        <node concept="macroPath" id="134" role="modJarPath">
          <ref role="macroRef" node="102" />
          <node concept="comp" id="135" role="compPart">
            <property role="head" value="lib" />
            <node concept="comp" id="136" role="tail">
              <property role="head" value="dep.jar" />
            </node>
          </node>
        </node>
      </node>
      <node concept="modJar" id="137" role="modDeps">
        <node concept="macroPath" id="138" role="modJarPath">
          <ref role="macroRef" node="105" />
          <node concept="comp" id="139" role="compPart">
            <property role="head" value="lib" />
            <node concept="comp" id="140" role="tail">
              <property role="head" value="skipped.jar" />
            </node>
          </node>
        </node>
        <node concept="modXml" id="141" role="modJarCustom" />
      </node>
      <node concept="projPath" id="142" role="modOut">
        <node concept="comp" id="143" role="compPart">
          <property role="head" value="solutions" />
          <node concept="comp" id="144" role="tail">
            <property role="head" value="my.sol" />
            <node concept="comp" id="145" role="tail">
              <property role="head" value="classes_gen" />
            </node>
          </node>
        </node>
      </node>
    </node>
    <node concept="mpsGen" id="146" role="parts">
      <property role="nameP" value="standalone.gen" />
      <property role="modUuid" value="gen-edge-1" />
      <node concept="projPath" id="147" role="modPath">
        <node concept="comp" id="148" role="compPart">
          <property role="head" value="gen" />
          <node concept="comp" id="149" role="tail">
            <property role="head" value="standalone.gen.msd" />
          </node>
        </node>
      </node>
      <node concept="modJava" id="156" role="modSources">
        <node concept="inFolder" id="157" role="modJavaFolder">
          <node concept="projPath" id="158" role="inFolderPath">
            <node concept="comp" id="159" role="compPart">
              <property role="head" value="gen" />
              <node concept="comp" id="160" role="tail">
                <property role="head" value="src" />
              </node>
            </node>
          </node>
        </node>
      </node>
    </node>
    <node concept="bl" id="150" role="layout">
      <node concept="blCopy" id="151" role="blChildren">
        <node concept="inFolders" id="152" role="blCopyFileset">
          <node concept="projPath" id="153" role="inFoldersDir">
            <node concept="comp" id="154" role="compPart">
              <property role="head" value="extra" />
            </node>
          </node>
          <node concept="selExclude" id="155" role="inFoldersSel">
            <property role="selExcludePat" value="tmp/**" />
          </node>
        </node>
      </node>
    </node>
  </node>

  <node concept="bp" id="200">
    <property role="nameP" value="edgeNoMakeTask" />
    <property role="baseDir" value="." />
    <node concept="mpsPlugin" id="201" role="plugins">
      <property role="useMakeTask" value="false" />
    </node>
    <node concept="mpsSol" id="202" role="parts">
      <property role="nameP" value="my.sol" />
      <property role="modUuid" value="sol-edge-2" />
      <node concept="projPath" id="203" role="modPath">
        <node concept="comp" id="204" role="compPart">
          <property role="head" value="my.sol.msd" />
        </node>
      </node>
      <node concept="projPath" id="205" role="modOut">
        <node concept="comp" id="206" role="compPart">
          <property role="head" value="classes_gen" />
        </node>
      </node>
    </node>
  </node>

  <node concept="bp" id="300">
    <property role="nameP" value="edgeTestReports" />
    <property role="baseDir" value="../.." />
    <node concept="testsPlugin" id="301" role="plugins" />
    <node concept="testAspect" id="302" role="aspects" />
    <node concept="testAspect" id="303" role="aspects">
      <node concept="testOptsC" id="304" role="testOpts">
        <node concept="projPath" id="305" role="reportsDir">
          <node concept="comp" id="306" role="compPart">
            <property role="head" value="build" />
            <node concept="comp" id="307" role="tail">
              <property role="head" value="reports" />
            </node>
          </node>
        </node>
        <node concept="bstr" id="308" role="openReport">
          <node concept="btext" id="309" role="bstrParts">
            <property role="btextVal" value="true" />
          </node>
        </node>
      </node>
    </node>
    <node concept="testAspect" id="310" role="aspects">
      <node concept="testOptsC" id="311" role="testOpts">
        <node concept="projPath" id="312" role="reportsDir">
          <node concept="comp" id="313" role="compPart">
            <property role="head" value="build" />
            <node concept="comp" id="314" role="tail">
              <property role="head" value="dyn" />
            </node>
          </node>
        </node>
        <node concept="bstr" id="315" role="openReport">
          <node concept="bvar" id="316" role="bstrParts" />
        </node>
      </node>
    </node>
    <node concept="testAspect" id="317" role="aspects">
      <node concept="testOptsC" id="318" role="testOpts">
        <node concept="cPath" id="319" role="reportsDir" />
      </node>
    </node>
  </node>

  <node concept="bp" id="400">
    <property role="nameP" value="edgeUnknownConcepts" />
    <property role="baseDir" value="." />
    <node concept="cPlug" id="401" role="plugins">
      <node concept="cNested" id="402" role="cInner" />
    </node>
    <node concept="cPlug" id="403" role="plugins" />
    <node concept="cMacro" id="410" role="macros" />
    <node concept="bl" id="404" role="layout">
      <node concept="cLay" id="405" role="blChildren">
        <node concept="cNested" id="406" role="cInner2" />
      </node>
      <node concept="blCopy" id="411" role="blChildren">
        <node concept="inFiles" id="412" role="blCopyFileset">
          <node concept="projPath" id="413" role="inFilesDir">
            <node concept="comp" id="414" role="compPart">
              <property role="head" value="sel-dir" />
            </node>
          </node>
          <node concept="cSel" id="415" role="inFilesSel" />
        </node>
      </node>
      <node concept="blFile" id="407" role="blChildren">
        <node concept="projPath" id="408" role="blFilePath">
          <node concept="comp" id="409" role="compPart">
            <property role="head" value="README.md" />
          </node>
        </node>
      </node>
    </node>
  </node>
</model>
