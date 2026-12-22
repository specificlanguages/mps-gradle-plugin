<?xml version='1.0' encoding='utf-8'?>
<model ref="r:9a5b6c7d-0004-4000-8000-000000000004(test.build.extraction.mpsBuildSample)">
  <persistence version="9" />
  <languages>
    <use id="798100da-4f0a-421a-b991-71f8c50ce5d2" name="jetbrains.mps.build" version="-1" />
    <use id="d5033cee-f632-44b6-b308-89d4fbde34ff" name="jetbrains.mps.build.startup" version="-1" />
    <use id="0cf935df-4699-4e9c-a132-fa109541cba3" name="jetbrains.mps.build.mps" version="8" />
    <use id="698a8d22-a104-47a0-ba8d-10e3ec237f13" name="jetbrains.mps.build.workflow" version="-1" />
    <use id="479c7a8c-02f9-43b5-9139-d910cb22f298" name="jetbrains.mps.core.xml" version="-1" />
  </languages>
  <imports />
  <registry>
    <language id="698a8d22-a104-47a0-ba8d-10e3ec237f13" name="jetbrains.mps.build.workflow">
      <concept id="2769948622284546675" name="jetbrains.mps.build.workflow.structure.BwfTask" flags="ng" index="2VaFvF">
        <child id="2769948622284546679" name="subTasks" index="2VaFvJ" />
      </concept>
      <concept id="2769948622284546677" name="jetbrains.mps.build.workflow.structure.BwfSubTask" flags="ng" index="2VaFvH">
        <child id="2769948622284606050" name="statements" index="2VaTZU" />
      </concept>
      <concept id="2769948622284768359" name="jetbrains.mps.build.workflow.structure.BwfAntStatement" flags="ng" index="2Vbh7Z">
        <child id="2769948622284768360" name="element" index="2Vbh7K" />
      </concept>
    </language>
    <language id="479c7a8c-02f9-43b5-9139-d910cb22f298" name="jetbrains.mps.core.xml">
      <concept id="6666499814681541919" name="jetbrains.mps.core.xml.structure.XmlTextValue" flags="ng" index="2pMdtt">
        <property id="6666499814681541920" name="text" index="2pMdty" />
      </concept>
      <concept id="6666499814681541921" name="jetbrains.mps.core.xml.structure.XmlEntityRefValue" flags="ng" index="2pMdtz">
        <property id="6666499814681543256" name="entityName" index="2pMiwq" />
      </concept>
      <concept id="6666499814681415858" name="jetbrains.mps.core.xml.structure.XmlElement" flags="ng" index="2pNNFK">
        <property id="6666499814681415862" name="tagName" index="2pNNFO" />
        <property id="6999033275467544021" name="shortEmptyNotation" index="qg3DV" />
        <child id="6666499814681415861" name="attributes" index="2pNNFR" />
      </concept>
      <concept id="6666499814681447923" name="jetbrains.mps.core.xml.structure.XmlAttribute" flags="ng" index="2pNUuL">
        <property id="6666499814681447926" name="attrName" index="2pNUuO" />
        <child id="6666499814681541918" name="value" index="2pMdts" />
      </concept>
    </language>
    <language id="798100da-4f0a-421a-b991-71f8c50ce5d2" name="jetbrains.mps.build">
      <concept id="5481553824944787378" name="jetbrains.mps.build.structure.BuildSourceProjectRelativePath" flags="ng" index="55IIr" />
      <concept id="3717132724152913083" name="jetbrains.mps.build.structure.BuildSource_JavaLibraryCP" flags="ng" index="25yagZ">
        <child id="3717132724152913085" name="classpath" index="25yagT" />
      </concept>
      <concept id="9126048691955220717" name="jetbrains.mps.build.structure.BuildLayout_File" flags="ng" index="28jJK3">
        <property id="9126048691955221291" name="filemode" index="28jJZ5" />
        <child id="9126048691955220774" name="parameters" index="28jJR8" />
        <child id="9126048691955220762" name="path" index="28jJRO" />
      </concept>
      <concept id="9126048691954557131" name="jetbrains.mps.build.structure.BuildLayout_Comment" flags="ng" index="28u9K_">
        <property id="9126048691954700811" name="text" index="28hIV_" />
      </concept>
      <concept id="2755237150521975431" name="jetbrains.mps.build.structure.BuildVariableMacroInitWithString" flags="ng" index="aVJcg">
        <child id="2755237150521975437" name="value" index="aVJcq" />
      </concept>
      <concept id="244868996532550359" name="jetbrains.mps.build.structure.BuildVariableMacroInitWithValueFromFile" flags="ng" index="hGsBp">
        <child id="244868996532550360" name="fileName" index="hGsBm" />
      </concept>
      <concept id="244868996532454372" name="jetbrains.mps.build.structure.BuildVariableMacroInitWithDate" flags="ng" index="hHN3E">
        <property id="244868996532454384" name="pattern" index="hHN3Y" />
      </concept>
      <concept id="7321017245476976379" name="jetbrains.mps.build.structure.BuildRelativePath" flags="ng" index="iG8Mu">
        <child id="7321017245477039051" name="compositePart" index="iGT6I" />
      </concept>
      <concept id="3767587139141066978" name="jetbrains.mps.build.structure.BuildVariableMacro" flags="ng" index="2kB4xC">
        <child id="2755237150521975432" name="initialValue" index="aVJcv" />
      </concept>
      <concept id="2754769020641646247" name="jetbrains.mps.build.structure.BuildSource_JavaDependencyModule" flags="ng" index="nCB5N">
        <property id="7259033139236507306" name="reexport" index="1Sh$E4" />
        <reference id="2754769020641646250" name="module" index="nCB5Y" />
      </concept>
      <concept id="2754769020641429190" name="jetbrains.mps.build.structure.BuildSource_JavaContentFolder" flags="ng" index="nFU4i">
        <property id="2754769020641429191" name="relativePath" index="nFU4j" />
        <property id="5248329904288265467" name="kind" index="3LZaj6" />
      </concept>
      <concept id="4993211115183325728" name="jetbrains.mps.build.structure.BuildProjectDependency" flags="ng" index="2sgV4H">
        <reference id="5617550519002745380" name="script" index="1l3spb" />
        <child id="4129895186893471026" name="artifacts" index="2JcizS" />
      </concept>
      <concept id="4993211115183250894" name="jetbrains.mps.build.structure.BuildSource_JavaDependencyLibrary" flags="ng" index="2sjeV3">
        <property id="5979287180587196968" name="reexport" index="2a2d0E" />
        <reference id="4993211115183250895" name="library" index="2sjeV2" />
      </concept>
      <concept id="3970102152660702410" name="jetbrains.mps.build.structure.BuildLayout_CopyGlobMapper" flags="ng" index="2$gBol">
        <property id="3970102152660874508" name="from" index="2$htvj" />
        <child id="3970102152660874509" name="to" index="2$htvi" />
      </concept>
      <concept id="3970102152660876447" name="jetbrains.mps.build.structure.BuildLayout_CopyRegexMapper" flags="ng" index="2$htT0">
        <property id="3970102152660876449" name="replace" index="2$htTY" />
        <property id="3970102152660876448" name="pattern" index="2$htTZ" />
      </concept>
      <concept id="927724900262033858" name="jetbrains.mps.build.structure.BuildSource_JavaOptions" flags="ng" index="2_Ic$z">
        <property id="927724900262398947" name="heapSize" index="2_GNG2" />
        <property id="927724900262033859" name="optionsName" index="2_Ic$y" />
        <property id="927724900262033861" name="generateDebugInfo" index="2_Ic$$" />
        <property id="927724900262033862" name="copyResources" index="2_Ic$B" />
        <property id="6998860900671147996" name="javaLevel" index="TZNOO" />
        <property id="2059109515400425365" name="compiler" index="3fwGa$" />
        <child id="927724900262033863" name="resourceSelectors" index="2_Ic$A" />
      </concept>
      <concept id="6859736767834557908" name="jetbrains.mps.build.structure.BuildSource_JavaDependencyExternalJar" flags="ng" index="2GhqfE">
        <child id="5610619299014309674" name="extJar" index="3yrxIG" />
      </concept>
      <concept id="1500819558096177282" name="jetbrains.mps.build.structure.BuildSource_JavaFiles" flags="ng" index="2GAZfH">
        <child id="1500819558096177283" name="resset" index="2GAZfG" />
      </concept>
      <concept id="2750015747481074431" name="jetbrains.mps.build.structure.BuildLayout_Files" flags="ng" index="2HvfSZ">
        <child id="2750015747481074432" name="path" index="2HvfZ0" />
        <child id="2750015747481074433" name="parameters" index="2HvfZ1" />
      </concept>
      <concept id="1258644073388922138" name="jetbrains.mps.build.structure.BuildSource_JavaJar" flags="ng" index="2HycW7">
        <child id="3717132724152837090" name="path" index="25ysHA" />
      </concept>
      <concept id="4380385936562003279" name="jetbrains.mps.build.structure.BuildString" flags="ng" index="NbPM2">
        <child id="4903714810883783243" name="parts" index="3MwsjC" />
      </concept>
      <concept id="6057319140845467763" name="jetbrains.mps.build.structure.BuildSource_JavaLibrary" flags="ng" index="PiPfp">
        <child id="6057319140845478673" name="elements" index="PiKyV" />
      </concept>
      <concept id="8618885170173601777" name="jetbrains.mps.build.structure.BuildCompositePath" flags="nn" index="2Ry0Ak">
        <property id="8618885170173601779" name="head" index="2Ry0Am" />
        <child id="8618885170173601778" name="tail" index="2Ry0An" />
      </concept>
      <concept id="2591537044435828007" name="jetbrains.mps.build.structure.BuildSource_CompilablePart" flags="ngI" index="Saw0h">
        <property id="7687809870062809395" name="withKotlin" index="ZpmtF" />
      </concept>
      <concept id="2591537044435828004" name="jetbrains.mps.build.structure.BuildLayout_CompileOutputOf" flags="ng" index="Saw0i">
        <reference id="2591537044435828006" name="module" index="Saw0g" />
      </concept>
      <concept id="2303926226081001727" name="jetbrains.mps.build.structure.BuildInputSingleFolder" flags="ng" index="TIC1d">
        <child id="2303926226081001728" name="path" index="TIC6M" />
      </concept>
      <concept id="6647099934206700647" name="jetbrains.mps.build.structure.BuildJavaPlugin" flags="ng" index="10PD9b" />
      <concept id="7181125477683216329" name="jetbrains.mps.build.structure.BuildExternalLayout" flags="ng" index="13uchq" />
      <concept id="7181125477683370806" name="jetbrains.mps.build.structure.BuildLayout_FileStub" flags="ng" index="13uQ2_">
        <child id="7181125477683370900" name="fileName" index="13uQ07" />
      </concept>
      <concept id="7181125477683417252" name="jetbrains.mps.build.structure.BuildExternalLayoutDependency" flags="ng" index="13uUGR">
        <reference id="7181125477683417255" name="layout" index="13uUGO" />
        <child id="7181125477683417254" name="artifacts" index="13uUGP" />
      </concept>
      <concept id="9184644532457106504" name="jetbrains.mps.build.structure.BuildLayout_CopyFilterReplaceRegex" flags="ng" index="1688n2">
        <property id="9184644532457106505" name="pattern" index="1688n3" />
        <property id="9184644532457106508" name="flags" index="1688n6" />
        <child id="9184644532457106506" name="value" index="1688n0" />
      </concept>
      <concept id="9184644532456496017" name="jetbrains.mps.build.structure.BuildLayout_AbstractCopy" flags="ng" index="16eZ8r">
        <child id="5248329904287857082" name="fileset" index="3LXIA7" />
      </concept>
      <concept id="7389400916848050074" name="jetbrains.mps.build.structure.BuildLayout_Jar" flags="ng" index="3981dx" />
      <concept id="7389400916848050071" name="jetbrains.mps.build.structure.BuildLayout_Zip" flags="ng" index="3981dG" />
      <concept id="7389400916848050060" name="jetbrains.mps.build.structure.BuildLayout_NamedContainer" flags="ng" index="3981dR">
        <child id="4380385936562148502" name="containerName" index="Nbhlr" />
      </concept>
      <concept id="7389400916848036984" name="jetbrains.mps.build.structure.BuildLayout_Folder" flags="ng" index="398223" />
      <concept id="7389400916848073810" name="jetbrains.mps.build.structure.BuildSource_JavaContentRoot" flags="ng" index="398b2D">
        <child id="2754769020641429197" name="folders" index="nFU4p" />
        <child id="7389400916848073811" name="basePath" index="398b2C" />
      </concept>
      <concept id="7389400916848073784" name="jetbrains.mps.build.structure.BuildSource_JavaModule" flags="ng" index="398b33">
        <child id="2754769020641646251" name="dependencies" index="nCB5Z" />
        <child id="7389400916848073826" name="sources" index="398b2p" />
        <child id="1659807394254323962" name="options" index="3_45bX" />
      </concept>
      <concept id="7389400916848136194" name="jetbrains.mps.build.structure.BuildFolderMacro" flags="ng" index="398rNT">
        <child id="7389400916848144618" name="defaultPath" index="398pKh" />
      </concept>
      <concept id="7389400916848153117" name="jetbrains.mps.build.structure.BuildSourceMacroRelativePath" flags="ng" index="398BVA">
        <reference id="7389400916848153130" name="macro" index="398BVh" />
      </concept>
      <concept id="4198392933254416812" name="jetbrains.mps.build.structure.BuildLayout_CopyFilterFixCRLF" flags="ng" index="3co7Ac">
        <property id="4198392933254416822" name="eol" index="3co7Am" />
        <property id="4198392933254551900" name="removeEOF" index="3cpA_W" />
      </concept>
      <concept id="5617550519002745364" name="jetbrains.mps.build.structure.BuildLayout" flags="ng" index="1l3spV" />
      <concept id="5617550519002745363" name="jetbrains.mps.build.structure.BuildProject" flags="ng" index="1l3spW">
        <property id="4915877860348071612" name="fileName" index="turDy" />
        <property id="5204048710541015587" name="internalBaseDirectory" index="2DA0ip" />
        <child id="4796668409958418110" name="scriptsDir" index="auvoZ" />
        <child id="6647099934206700656" name="plugins" index="10PD9s" />
        <child id="7389400916848080626" name="parts" index="3989C9" />
        <child id="3542413272732620719" name="aspects" index="1hWBAP" />
        <child id="5617550519002745381" name="dependencies" index="1l3spa" />
        <child id="5617550519002745378" name="macros" index="1l3spd" />
        <child id="5617550519002745372" name="layout" index="1l3spN" />
      </concept>
      <concept id="8654221991637384182" name="jetbrains.mps.build.structure.BuildFileIncludesSelector" flags="ng" index="3qWCbU">
        <property id="8654221991637384184" name="pattern" index="3qWCbO" />
      </concept>
      <concept id="8577651205286814211" name="jetbrains.mps.build.structure.BuildLayout_Tar" flags="ng" index="1tmT9g">
        <property id="1979010778009209128" name="compression" index="AB_bT" />
      </concept>
      <concept id="4701820937132281259" name="jetbrains.mps.build.structure.BuildCustomWorkflow" flags="ng" index="1y0Vig">
        <child id="4701820937132281260" name="parts" index="1y0Vin" />
      </concept>
      <concept id="4701820937132344003" name="jetbrains.mps.build.structure.BuildLayout_Container" flags="ngI" index="1y1bJS">
        <child id="7389400916848037006" name="children" index="39821P" />
      </concept>
      <concept id="5610619299013057363" name="jetbrains.mps.build.structure.BuildLayout_ImportContent" flags="ng" index="3ygNvl">
        <reference id="5610619299013057365" name="target" index="3ygNvj" />
        <child id="6789562173791401562" name="selectors" index="1juEy9" />
      </concept>
      <concept id="5610619299014446503" name="jetbrains.mps.build.structure.BuildSource_JavaLibraryExternalJar" flags="ng" index="3yqu4x">
        <child id="5610619299014446504" name="extJar" index="3yqu4I" />
      </concept>
      <concept id="5610619299014531832" name="jetbrains.mps.build.structure.BuildSource_JavaLibraryExternalJarFolder" flags="ng" index="3yqFpY">
        <child id="5610619299014531834" name="extFolder" index="3yqFpW" />
      </concept>
      <concept id="5610619299014531647" name="jetbrains.mps.build.structure.BuildSource_JavaExternalJarFolderRef" flags="ng" index="3yqFqT">
        <reference id="5610619299014531648" name="folder" index="3yqFr6" />
      </concept>
      <concept id="5610619299014309452" name="jetbrains.mps.build.structure.BuildSource_JavaExternalJarRef" flags="ng" index="3yrxFa">
        <reference id="5610619299014309453" name="jar" index="3yrxFb" />
      </concept>
      <concept id="7753544965996647428" name="jetbrains.mps.build.structure.BuildLayout_FilesOf" flags="ng" index="1zDrgl">
        <reference id="7753544965996647430" name="element" index="1zDrgn" />
      </concept>
      <concept id="1659807394254684269" name="jetbrains.mps.build.structure.BuildSource_JavaResources" flags="ng" index="3_5H9E">
        <child id="1659807394254684272" name="fileset" index="3_5H9R" />
      </concept>
      <concept id="1659807394254261074" name="jetbrains.mps.build.structure.BuildSource_JavaModuleOptions" flags="ng" index="3_7P_l">
        <reference id="1659807394254038315" name="compileOptions" index="3_7fsG" />
      </concept>
      <concept id="841011766565753074" name="jetbrains.mps.build.structure.BuildLayout_Import" flags="ng" index="3_I8Xc">
        <reference id="841011766565753076" name="target" index="3_I8Xa" />
      </concept>
      <concept id="841011766566059607" name="jetbrains.mps.build.structure.BuildStringNotEmpty" flags="ng" index="3_J27D" />
      <concept id="5248329904288051111" name="jetbrains.mps.build.structure.BuildFileExcludeSelector" flags="ng" index="3LWZYq">
        <property id="5248329904288051112" name="pattern" index="3LWZYl" />
      </concept>
      <concept id="5248329904288051100" name="jetbrains.mps.build.structure.BuildFileIncludeSelector" flags="ng" index="3LWZYx">
        <property id="5248329904288051101" name="pattern" index="3LWZYw" />
      </concept>
      <concept id="5248329904287857081" name="jetbrains.mps.build.structure.BuildLayout_Copy" flags="ng" index="3LXIA4" />
      <concept id="5248329904287794596" name="jetbrains.mps.build.structure.BuildInputFiles" flags="ng" index="3LXTmp">
        <child id="5248329904287794598" name="dir" index="3LXTmr" />
        <child id="5248329904287794679" name="selectors" index="3LXTna" />
      </concept>
      <concept id="4903714810883702019" name="jetbrains.mps.build.structure.BuildTextStringPart" flags="ng" index="3Mxwew">
        <property id="4903714810883755350" name="text" index="3MwjfP" />
      </concept>
      <concept id="4903714810883702017" name="jetbrains.mps.build.structure.BuildVarRefStringPart" flags="ng" index="3Mxwey">
        <reference id="4903714810883702018" name="macro" index="3Mxwex" />
      </concept>
      <concept id="8404904817668627802" name="jetbrains.mps.build.structure.BuildVariableMacroInitWithFileContent" flags="ng" index="3SJUkW">
        <child id="8404904817668744912" name="fileName" index="3SIlUQ" />
      </concept>
      <concept id="202934866059043946" name="jetbrains.mps.build.structure.BuildLayout_EchoProperties" flags="ng" index="1TblL5">
        <child id="202934866059043948" name="fileName" index="1TblL3" />
        <child id="202934866059043962" name="entries" index="1TblLl" />
      </concept>
      <concept id="202934866059043959" name="jetbrains.mps.build.structure.BuildLayout_EchoPropertyEntry" flags="ng" index="1TblLo">
        <property id="202934866059043960" name="key" index="1TblLn" />
        <child id="202934866059043961" name="value" index="1TblLm" />
      </concept>
    </language>
    <language id="ceab5195-25ea-4f22-9b92-103b95ca8c0c" name="jetbrains.mps.lang.core">
      <concept id="1133920641626" name="jetbrains.mps.lang.core.structure.BaseConcept" flags="ng" index="2VYdi">
        <property id="1193676396447" name="virtualPackage" index="3GE5qa" />
      </concept>
      <concept id="1169194658468" name="jetbrains.mps.lang.core.structure.INamedConcept" flags="ngI" index="TrEIO">
        <property id="1169194664001" name="name" index="TrG5h" />
      </concept>
    </language>
    <language id="d5033cee-f632-44b6-b308-89d4fbde34ff" name="jetbrains.mps.build.startup">
      <concept id="3885435385580582732" name="jetbrains.mps.build.startup.structure.SimpleVmOptions" flags="ng" index="26Ea6D">
        <property id="3885435385580582733" name="options" index="26Ea6C" />
        <property id="5842819808956906658" name="commented" index="2eq24a" />
      </concept>
      <concept id="3885435385580582153" name="jetbrains.mps.build.startup.structure.ClassPathItem" flags="ng" index="26EafG">
        <property id="3885435385580582154" name="path" index="26EafJ" />
      </concept>
      <concept id="3885435385580582152" name="jetbrains.mps.build.startup.structure.MpsStartupScript" flags="ng" index="26EafH">
        <property id="3885435385580582155" name="startupFolder" index="26EafI" />
        <property id="3885435385580631186" name="startupClass" index="26FY9R" />
        <reference id="3505522814897007561" name="branding" index="1_kbm$" />
        <child id="3885435385580582696" name="bootClasspath" index="26Ea7d" />
        <child id="3885435385580627556" name="vmOptions" index="26FZ21" />
        <child id="2693344784283221851" name="vmOptions64" index="2hID6k" />
      </concept>
      <concept id="1731640411964205218" name="jetbrains.mps.build.startup.structure.TextLine" flags="ng" index="2DRAP_">
        <property id="1731640411964798937" name="text" index="2DPR8u" />
      </concept>
      <concept id="1731640411964205180" name="jetbrains.mps.build.startup.structure.TextFile" flags="ng" index="2DRAQV">
        <child id="1731640411964205233" name="lines" index="2DRAPQ" />
      </concept>
    </language>
    <language id="0cf935df-4699-4e9c-a132-fa109541cba3" name="jetbrains.mps.build.mps">
      <concept id="6818892319992984815" name="jetbrains.mps.build.mps.structure.BuildMps_TipsPackage" flags="ng" index="20sUq0">
        <reference id="7323166234190549907" name="tips" index="21GgXK" />
      </concept>
      <concept id="6503355885715333289" name="jetbrains.mps.build.mps.structure.BuildMpsAspect" flags="ng" index="2igEWh">
        <property id="6503355885715353788" name="bootstrap" index="2igJW4" />
      </concept>
      <concept id="7832771629084799699" name="jetbrains.mps.build.mps.structure.BuildMps_IdeaPluginVendor" flags="ng" index="2iUeEo">
        <property id="7832771629084799702" name="name" index="2iUeEt" />
        <property id="7832771629084799701" name="url" index="2iUeEu" />
      </concept>
      <concept id="6592112598314586625" name="jetbrains.mps.build.mps.structure.BuildMps_IdeaPluginGroup" flags="ng" index="m$f5U">
        <reference id="6592112598314586626" name="group" index="m$f5T" />
      </concept>
      <concept id="6592112598314498932" name="jetbrains.mps.build.mps.structure.BuildMps_IdeaPlugin" flags="ng" index="m$_wf">
        <property id="6592112598314498927" name="id" index="m$_wk" />
        <property id="4972001163784560067" name="pluginXmlProvided" index="1NdglO" />
        <child id="7832771629084912518" name="vendor" index="2iVFfd" />
        <child id="6592112598314498931" name="version" index="m$_w8" />
        <child id="6592112598314499050" name="content" index="m$_yh" />
        <child id="6592112598314499028" name="dependencies" index="m$_yJ" />
        <child id="6592112598314499021" name="name" index="m$_yQ" />
        <child id="6592112598314855574" name="containerName" index="m_cZH" />
        <child id="1238980147629899306" name="pluginXml" index="I30fb" />
        <child id="2172791612906637490" name="description" index="3s6cr7" />
      </concept>
      <concept id="6592112598314498926" name="jetbrains.mps.build.mps.structure.BuildMpsLayout_Plugin" flags="ng" index="m$_wl">
        <reference id="6592112598314801433" name="plugin" index="m_rDy" />
        <child id="3570488090019868128" name="packagingType" index="pUk7w" />
      </concept>
      <concept id="6592112598314499036" name="jetbrains.mps.build.mps.structure.BuildMps_IdeaPluginModule" flags="ng" index="m$_yB">
        <reference id="6592112598314499037" name="target" index="m$_yA" />
      </concept>
      <concept id="6592112598314499027" name="jetbrains.mps.build.mps.structure.BuildMps_IdeaPluginDependency" flags="ng" index="m$_yC">
        <reference id="6592112598314499066" name="target" index="m$_y1" />
      </concept>
      <concept id="6592112598314795900" name="jetbrains.mps.build.mps.structure.BuildMpsLayout_PluginDescriptor" flags="ng" index="m_q07">
        <reference id="6592112598314795901" name="plugin" index="m_q06" />
      </concept>
      <concept id="3570488090019868064" name="jetbrains.mps.build.mps.structure.BuildMpsLayout_ManualPluginLayoutType" flags="ng" index="pUk6w" />
      <concept id="3570488090019868065" name="jetbrains.mps.build.mps.structure.BuildMpsLayout_AutoPluginLayoutType" flags="ng" index="pUk6x" />
      <concept id="7939233666839079194" name="jetbrains.mps.build.mps.structure.BuildMps_ModuleRef" flags="ng" index="2EVzJI">
        <reference id="7939233666839079195" name="module" index="2EVzJJ" />
      </concept>
      <concept id="1500819558095907805" name="jetbrains.mps.build.mps.structure.BuildMps_Group" flags="ng" index="2G$12M">
        <child id="1500819558095907806" name="modules" index="2G$12L" />
      </concept>
      <concept id="781140262677906392" name="jetbrains.mps.build.mps.structure.BuildMps_BrandingCompany" flags="ng" index="IuM$Q">
        <child id="781140262677906402" name="url" index="IuM$c" />
        <child id="781140262677906401" name="name" index="IuM$f" />
        <child id="2355727383336213970" name="copyrightStar" index="3fQQh0" />
      </concept>
      <concept id="1265949165890536423" name="jetbrains.mps.build.mps.structure.BuildMpsLayout_ModuleJars" flags="ng" index="L2wRC">
        <property id="7918752904810477378" name="stripImplementation" index="2IHNyd" />
        <reference id="1265949165890536425" name="module" index="L2wRA" />
        <child id="4356762679305730677" name="jarLocations" index="3yL2VB" />
        <child id="3335207478148056905" name="deployedJar" index="3PtcVe" />
      </concept>
      <concept id="8971171305100238972" name="jetbrains.mps.build.mps.structure.BuildMps_ModuleDependencyTargetLanguage" flags="ng" index="Rbm2T">
        <reference id="3189788309731922643" name="language" index="1E1Vl2" />
      </concept>
      <concept id="868032131020265945" name="jetbrains.mps.build.mps.structure.BuildMPSPlugin" flags="ng" index="3b7kt6" />
      <concept id="2105528055260548241" name="jetbrains.mps.build.mps.structure.BuildMpsLayout_FolderWithSources" flags="ng" index="1bldCd" />
      <concept id="5253498789149381388" name="jetbrains.mps.build.mps.structure.BuildMps_Module" flags="ng" index="3bQrTs">
        <property id="2928402740576877067" name="javaCode" index="3vZFNd" />
        <child id="5253498789149547825" name="sources" index="3bR31x" />
        <child id="5253498789149547704" name="dependencies" index="3bR37C" />
      </concept>
      <concept id="5253498789149585690" name="jetbrains.mps.build.mps.structure.BuildMps_ModuleDependencyOnModule" flags="ng" index="3bR9La">
        <property id="5253498789149547713" name="reexport" index="3bR36h" />
        <reference id="5253498789149547705" name="module" index="3bR37D" />
      </concept>
      <concept id="978600701690054692" name="jetbrains.mps.build.mps.structure.GeneratorInternal_String" flags="ng" index="1cIVw3">
        <property id="978600701690054695" name="path" index="1cIVw0" />
      </concept>
      <concept id="8174907532631605600" name="jetbrains.mps.build.mps.structure.BuildMps_TipsDir" flags="ng" index="3jnLDQ">
        <child id="5102190059026414892" name="path" index="U0IfZ" />
      </concept>
      <concept id="8174907532628842428" name="jetbrains.mps.build.mps.structure.BuildMps_Tips" flags="ng" index="3jsGME">
        <child id="8174907532631382423" name="imports" index="3jmSa1" />
      </concept>
      <concept id="7655580649838764660" name="jetbrains.mps.build.mps.structure.BuildMpsLayout_ModuleXml" flags="ng" index="1kK7hY">
        <reference id="7655580649838764661" name="module" index="1kK7hZ" />
        <child id="7477562766051177430" name="sourceDescriptorFile" index="2JVP1x" />
        <child id="6654070855063054711" name="libraryEntries" index="1622H7" />
        <child id="8488591998064324395" name="classpathEntries" index="3E5mpp" />
        <child id="506537499308757750" name="sourcesJarLocation" index="3SGgvt" />
      </concept>
      <concept id="763829979718664966" name="jetbrains.mps.build.mps.structure.BuildMps_ModuleResources" flags="ng" index="3rtmxn">
        <child id="763829979718664967" name="files" index="3rtmxm" />
      </concept>
      <concept id="5507251971038816436" name="jetbrains.mps.build.mps.structure.BuildMps_Generator" flags="ng" index="1yeLz9">
        <reference id="868963075225252684" name="sourceLanguage" index="hH5Ss" />
      </concept>
      <concept id="4356762679305675652" name="jetbrains.mps.build.mps.structure.BuildMpsLayout_ModuleXml_CustomJarLocation" flags="ng" index="3yLZsm">
        <property id="4356762679305675654" name="packagedLocation" index="3yLZsk" />
        <child id="4356762679305675653" name="path" index="3yLZsn" />
      </concept>
      <concept id="7753544965996377997" name="jetbrains.mps.build.mps.structure.BuildMps_Branding" flags="ng" index="1zClus">
        <property id="3497141547781541445" name="minor" index="2OjLBK" />
        <property id="3497141547781541444" name="major" index="2OjLBL" />
        <property id="3497141547781541446" name="eap" index="2OjLBN" />
        <child id="6222348044815161049" name="vendor" index="6lYTd" />
        <child id="6845119683729424406" name="customXmlElement" index="27hc03" />
        <child id="6845119683729337285" name="progressY" index="27hAJg" />
        <child id="6845119683729294884" name="progressColor" index="27hGoL" />
        <child id="6845119683729280452" name="icon" index="27igRh" />
        <child id="7962467864633062782" name="progressHeight" index="2gqIGF" />
        <child id="922958177840117051" name="script" index="2gvbiD" />
        <child id="6108265972537182996" name="splashScreen" index="2EqU2t" />
        <child id="6108265972537229337" name="buildNumber" index="2EteIg" />
        <child id="6108265972537335245" name="updateWebsite" index="2Etnp4" />
        <child id="6108265972537372847" name="product" index="2EtHGA" />
        <child id="6108265972537372848" name="fullName" index="2EtHGT" />
        <child id="8795525031433238889" name="textColor" index="HFo83" />
        <child id="781140262677914381" name="company" index="IuKBz" />
        <child id="781140262677906594" name="whatsnew" index="IuMTc" />
        <child id="8877724874822185910" name="feedbackUrl" index="2Mmf0a" />
        <child id="3497141547781549827" name="codename" index="2OjNyQ" />
        <child id="1462305029084462472" name="buildDate" index="R$TG_" />
        <child id="62678610895108195" name="svg_small" index="1hH5mY" />
        <child id="62678610895108142" name="svg" index="1hH5nN" />
        <child id="772379520210716142" name="welcomeLogo" index="3vi$VU" />
        <child id="437343344536486297" name="help" index="1xUO3H" />
        <child id="5894421362118014164" name="thirdparty" index="3$iogF" />
        <child id="5894421362117677753" name="keymap" index="3$GE96" />
        <child id="5894421362117323157" name="support" index="3$HL_E" />
        <child id="5894421362116952242" name="documentation" index="3$Ir1d" />
        <child id="1084163669516664629" name="copyrightForeground" index="3KTKoD" />
        <child id="1084163669516639223" name="foreground" index="3KTYbF" />
        <child id="4157435862321767641" name="version" index="3ZAC$U" />
      </concept>
      <concept id="7753544965996489991" name="jetbrains.mps.build.mps.structure.BuildMps_BrandingUpdateSite" flags="ng" index="1zDKOm">
        <child id="6108265972537335225" name="updateUrl" index="2EtnoK" />
        <child id="6108265972537335224" name="checkUrl" index="2EtnoL" />
        <child id="8795525031433091059" name="updateChannel" index="HFWMp" />
      </concept>
      <concept id="7753544965996489992" name="jetbrains.mps.build.mps.structure.BuildMps_BrandingHelp" flags="ng" index="1zDKOp">
        <child id="437343344536486294" name="url" index="1xUO3y" />
        <child id="437343344536486295" name="root" index="1xUO3z" />
        <child id="437343344536486296" name="file" index="1xUO3G" />
      </concept>
      <concept id="1692280246134781712" name="jetbrains.mps.build.mps.structure.BuildMpsLayout_ModuleSources" flags="ng" index="3$exzU">
        <reference id="1692280246134781713" name="module" index="3$exzV" />
      </concept>
      <concept id="5894421362117677519" name="jetbrains.mps.build.mps.structure.BuildMps_BrandingKeymap" flags="ng" index="3$GE4K">
        <child id="5894421362117677528" name="mac" index="3$GE4B" />
        <child id="5894421362117677523" name="win" index="3$GE4G" />
      </concept>
      <concept id="4278635856200817744" name="jetbrains.mps.build.mps.structure.BuildMps_ModuleModelRoot" flags="ng" index="1BupzO">
        <property id="8137134783396907368" name="convert2binary" index="1Hdu6h" />
        <property id="8137134783396676838" name="extracted" index="1HemKv" />
        <property id="2889113830911481881" name="deployFolderName" index="3ZfqAx" />
        <child id="8137134783396676835" name="location" index="1HemKq" />
      </concept>
      <concept id="4278635856200826393" name="jetbrains.mps.build.mps.structure.BuildMps_ModuleDependencyJar" flags="ng" index="1BurEX">
        <child id="2798275735916344703" name="customLocation" index="2gdwQb" />
        <child id="4278635856200826394" name="path" index="1BurEY" />
      </concept>
      <concept id="4278635856200794926" name="jetbrains.mps.build.mps.structure.BuildMps_ModuleDependencyExtendLanguage" flags="ng" index="1Busua">
        <reference id="4278635856200794928" name="language" index="1Busuk" />
      </concept>
      <concept id="3189788309731981027" name="jetbrains.mps.build.mps.structure.BuildMps_ModuleSolutionRuntime" flags="ng" index="1E0d5M">
        <reference id="3189788309731981028" name="solution" index="1E0d5P" />
      </concept>
      <concept id="3189788309731840247" name="jetbrains.mps.build.mps.structure.BuildMps_Solution" flags="ng" index="1E1JtA">
        <property id="269707337715731330" name="sourcesKind" index="aoJFB" />
      </concept>
      <concept id="3189788309731840248" name="jetbrains.mps.build.mps.structure.BuildMps_Language" flags="ng" index="1E1JtD">
        <child id="7939233666839079197" name="accessory" index="2EVzJD" />
        <child id="3189788309731917348" name="runtime" index="1E1XAP" />
        <child id="9200313594498201639" name="generator" index="1TViLv" />
      </concept>
      <concept id="3189788309731928315" name="jetbrains.mps.build.mps.structure.BuildMps_ModuleDependencyOnJavaModule" flags="ng" index="1E1SXE">
        <property id="3189788309731928316" name="reexport" index="1E1SXH" />
        <reference id="3189788309731928317" name="module" index="1E1SXG" />
        <child id="7330083795456493634" name="javaLibLocation" index="17Grwy" />
      </concept>
      <concept id="3189788309731922642" name="jetbrains.mps.build.mps.structure.BuildMps_ModuleDependencyUseLanguage" flags="ng" index="1E1Vl3">
        <reference id="3189788309731922643" name="language" index="1E1Vl3" />
      </concept>
      <concept id="322010710375794190" name="jetbrains.mps.build.mps.structure.BuildMps_DevKit" flags="ng" index="3LEwk6">
        <child id="322010710375805250" name="extends" index="3LEz9a" />
        <child id="322010710375832962" name="exports" index="3LEDUa" />
      </concept>
      <concept id="322010710375805242" name="jetbrains.mps.build.mps.structure.BuildMps_DevKitRef" flags="ng" index="3LEz8M">
        <reference id="322010710375805243" name="devkit" index="3LEz8N" />
      </concept>
      <concept id="322010710375832938" name="jetbrains.mps.build.mps.structure.BuildMps_DevKitExportLanguage" flags="ng" index="3LEDTy">
        <reference id="322010710375832947" name="language" index="3LEDTV" />
      </concept>
      <concept id="322010710375832954" name="jetbrains.mps.build.mps.structure.BuildMps_DevKitExportSolution" flags="ng" index="3LEDTM">
        <reference id="322010710375832955" name="solution" index="3LEDTN" />
      </concept>
      <concept id="322010710375871467" name="jetbrains.mps.build.mps.structure.BuildMps_AbstractModule" flags="ng" index="3LEN3z">
        <property id="8369506495128725901" name="compact" index="BnDLt" />
        <property id="322010710375892619" name="uuid" index="3LESm3" />
        <child id="322010710375956261" name="path" index="3LF7KH" />
      </concept>
      <concept id="3335207478148059730" name="jetbrains.mps.build.mps.structure.BuildMpsLayout_ModuleJarContent" flags="ng" index="3PtdJl" />
      <concept id="7259033139236285166" name="jetbrains.mps.build.mps.structure.BuildMps_ExtractedModuleDependency" flags="nn" index="1SiIV0">
        <child id="7259033139236285167" name="dependency" index="1SiIV1" />
      </concept>
      <concept id="4157435862321765764" name="jetbrains.mps.build.mps.structure.BuildMps_BrandingVersion" flags="ng" index="3ZAF1B">
        <child id="4157435862321765794" name="versionEap" index="3ZAF11" />
        <child id="4157435862321765793" name="versionBugfixNr" index="3ZAF12" />
        <child id="4157435862321765792" name="versionMinor" index="3ZAF13" />
        <child id="4157435862321765791" name="versionMajor" index="3ZAF1W" />
      </concept>
    </language>
  </registry>
  <node concept="1l3spW" id="3IKDaVZmzS6">
    <property role="TrG5h" value="mps" />
    <property role="turDy" value="mps.xml" />
    <property role="3GE5qa" value="ide" />
    <property role="2DA0ip" value="../../../../" />
    <node concept="2kB4xC" id="3IKDaVZnAxg" role="1l3spd">
      <property role="TrG5h" value="build.number" />
      <node concept="3SJUkW" id="5FVH0wUOs_w" role="aVJcv">
        <node concept="55IIr" id="5FVH0wUOs_x" role="3SIlUQ">
          <node concept="2Ry0Ak" id="5FVH0wUOs_z" role="iGT6I">
            <property role="2Ry0Am" value="build.txt" />
          </node>
        </node>
      </node>
    </node>
    <node concept="2sgV4H" id="5sovPIfSiFb" role="1l3spa">
      <ref role="1l3spb" node="7pdFgzxlDme" resolve="mpsBuild" />
    </node>
    <node concept="2sgV4H" id="3E9C6pCXZ97" role="1l3spa">
      <ref role="1l3spb" node="3E9C6pCXzPk" resolve="mpsConsolePlugin" />
    </node>
    <node concept="1zClus" id="6Iq8148fw_a" role="3989C9">
      <property role="2OjLBK" value="2" />
      <property role="TrG5h" value="MPS" />
      <property role="2OjLBL" value="2020" />
      <property role="2OjLBN" value="true" />
      <node concept="3_J27D" id="6Iq8148f_Zd" role="HFo83">
        <node concept="3Mxwew" id="6Iq8148f_Ze" role="3MwsjC">
          <property role="3MwjfP" value="FFFFFF" />
        </node>
      </node>
      <node concept="IuM$Q" id="57dcfYPs$xS" role="IuKBz">
        <node concept="NbPM2" id="22LepbJr9jE" role="3fQQh0">
          <node concept="3Mxwew" id="22LepbJ_ikV" role="3MwsjC">
            <property role="3MwjfP" value="2009" />
          </node>
        </node>
        <node concept="3_J27D" id="57dcfYPs$xT" role="IuM$f">
          <node concept="3Mxwew" id="57dcfYPs$xY" role="3MwsjC">
            <property role="3MwjfP" value="JetBrains s.r.o." />
          </node>
        </node>
        <node concept="3_J27D" id="57dcfYPs$xU" role="IuM$c">
          <node concept="3Mxwew" id="57dcfYPs$y0" role="3MwsjC">
            <property role="3MwjfP" value="https://www.jetbrains.com/?fromIDE" />
          </node>
        </node>
      </node>
      <node concept="NbPM2" id="57dcfYPuvRo" role="3$Ir1d">
        <node concept="3Mxwew" id="57dcfYPuvRn" role="3MwsjC">
          <property role="3MwjfP" value="https://www.jetbrains.com/help/mps/" />
        </node>
        <node concept="3Mxwey" id="423KI0WYOCA" role="3MwsjC">
          <ref role="3Mxwex" node="3AMbuf1a7Ob" resolve="version.major" />
        </node>
        <node concept="3Mxwew" id="5wXjA2hGI_n" role="3MwsjC">
          <property role="3MwjfP" value="." />
        </node>
        <node concept="3Mxwey" id="423KI0WYOCE" role="3MwsjC">
          <ref role="3Mxwex" node="3AMbuf1a7Of" resolve="version.minor" />
        </node>
        <node concept="3Mxwew" id="423KI0WYOrq" role="3MwsjC">
          <property role="3MwjfP" value="/fast-track-to-mps.html" />
        </node>
      </node>
      <node concept="NbPM2" id="57dcfYPvJMC" role="3$HL_E">
        <node concept="3Mxwew" id="57dcfYPvJMB" role="3MwsjC">
          <property role="3MwjfP" value="https://www.jetbrains.com/support/mps/index.html" />
        </node>
      </node>
      <node concept="NbPM2" id="57dcfYPvOHW" role="IuMTc">
        <node concept="3Mxwew" id="57dcfYPvOHV" role="3MwsjC">
          <property role="3MwjfP" value="https://www.jetbrains.com/mps/whatsnew/index.html" />
        </node>
      </node>
      <node concept="3$GE4K" id="57dcfYPx6EW" role="3$GE96">
        <node concept="3_J27D" id="57dcfYPx6EX" role="3$GE4B">
          <node concept="3Mxwew" id="57dcfYPx6F4" role="3MwsjC">
            <property role="3MwjfP" value="https://www.jetbrains.com/help/mps/" />
          </node>
          <node concept="3Mxwey" id="423KI0WYOPZ" role="3MwsjC">
            <ref role="3Mxwex" node="3AMbuf1a7Ob" resolve="version.major" />
          </node>
          <node concept="3Mxwew" id="5wXjA2hGI_g" role="3MwsjC">
            <property role="3MwjfP" value="." />
          </node>
          <node concept="3Mxwey" id="423KI0WYOQ3" role="3MwsjC">
            <ref role="3Mxwex" node="3AMbuf1a7Of" resolve="version.minor" />
          </node>
          <node concept="3Mxwew" id="423KI0WYOPY" role="3MwsjC">
            <property role="3MwjfP" value="/default-keymap-reference.html" />
          </node>
        </node>
        <node concept="3_J27D" id="57dcfYPx6EY" role="3$GE4G">
          <node concept="3Mxwew" id="57dcfYPx6F2" role="3MwsjC">
            <property role="3MwjfP" value="https://www.jetbrains.com/help/mps/" />
          </node>
          <node concept="3Mxwey" id="423KI0WYOPP" role="3MwsjC">
            <ref role="3Mxwex" node="3AMbuf1a7Ob" resolve="version.major" />
          </node>
          <node concept="3Mxwew" id="5wXjA2hGI_9" role="3MwsjC">
            <property role="3MwjfP" value="." />
          </node>
          <node concept="3Mxwey" id="423KI0WYOPT" role="3MwsjC">
            <ref role="3Mxwex" node="3AMbuf1a7Of" resolve="version.minor" />
          </node>
          <node concept="3Mxwew" id="423KI0WYOPO" role="3MwsjC">
            <property role="3MwjfP" value="/default-keymap-reference.html" />
          </node>
        </node>
      </node>
      <node concept="NbPM2" id="57dcfYPyp3M" role="3$iogF" />
      <node concept="NbPM2" id="5VYK1npNzOH" role="27hAJg">
        <node concept="3Mxwew" id="2hO$9EYxvZm" role="3MwsjC">
          <property role="3MwjfP" value="396" />
        </node>
      </node>
      <node concept="NbPM2" id="5VYK1npNzOD" role="27hGoL">
        <node concept="3Mxwew" id="5VYK1npNzOC" role="3MwsjC">
          <property role="3MwjfP" value="FFFFFF" />
        </node>
      </node>
      <node concept="55IIr" id="5VYK1npK8$T" role="27igRh">
        <node concept="2Ry0Ak" id="5VYK1npK8$Y" role="iGT6I">
          <property role="2Ry0Am" value="workbench" />
          <node concept="2Ry0Ak" id="5VYK1npK8_3" role="2Ry0An">
            <property role="2Ry0Am" value="mps-icons" />
            <node concept="2Ry0Ak" id="5VYK1npK8_a" role="2Ry0An">
              <property role="2Ry0Am" value="source" />
              <node concept="2Ry0Ak" id="5VYK1npK8_f" role="2Ry0An">
                <property role="2Ry0Am" value="MPS.ico" />
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="2pNNFK" id="5VYK1npK8$K" role="27hc03">
        <property role="2pNNFO" value="jetbrains-tv" />
        <property role="qg3DV" value="true" />
        <node concept="2pNUuL" id="5VYK1npK8$P" role="2pNNFR">
          <property role="2pNUuO" value="url" />
          <node concept="2pMdtt" id="5VYK1npK8$R" role="2pMdts">
            <property role="2pMdty" value="https://www.youtube.com/user/JetBrainsTV/search?query=MPS" />
          </node>
        </node>
      </node>
      <node concept="55IIr" id="ES2LjlZRAH" role="3vi$VU">
        <node concept="2Ry0Ak" id="ES2LjlZRAI" role="iGT6I">
          <property role="2Ry0Am" value="workbench" />
          <node concept="2Ry0Ak" id="ES2LjlZRAJ" role="2Ry0An">
            <property role="2Ry0Am" value="mps-icons" />
            <node concept="2Ry0Ak" id="ES2LjlZRAK" role="2Ry0An">
              <property role="2Ry0Am" value="source" />
              <node concept="2Ry0Ak" id="2HvzxdKXgE5" role="2Ry0An">
                <property role="2Ry0Am" value="MPS_welcomeScreen.png" />
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="3_J27D" id="6Iq8148fw_d" role="2EteIg">
        <node concept="3Mxwey" id="6Iq8148f_ZS" role="3MwsjC">
          <ref role="3Mxwex" node="3IKDaVZnAxg" resolve="build.number" />
        </node>
      </node>
      <node concept="3_J27D" id="6Iq8148fw_i" role="2EtHGA">
        <node concept="3Mxwew" id="6Iq8148f_Z2" role="3MwsjC">
          <property role="3MwjfP" value="MPS" />
        </node>
      </node>
      <node concept="3_J27D" id="6Iq8148fw_j" role="2EtHGT">
        <node concept="3Mxwew" id="6Iq8148f_ZO" role="3MwsjC">
          <property role="3MwjfP" value="JetBrains MPS" />
        </node>
      </node>
      <node concept="1zDKOm" id="6Iq8148f_YT" role="2Etnp4">
        <node concept="3_J27D" id="6Iq8148f_YU" role="2EtnoL">
          <node concept="3Mxwew" id="6Iq8148f_YY" role="3MwsjC">
            <property role="3MwjfP" value="https://www.jetbrains.com/mps/update.xml" />
          </node>
        </node>
        <node concept="3_J27D" id="6Iq8148f_YV" role="2EtnoK">
          <node concept="3Mxwew" id="6Iq8148f_YZ" role="3MwsjC">
            <property role="3MwjfP" value="https://www.jetbrains.com/mps/download/?utm_source=product&amp;utm_media=link&amp;utm_campaign=MPS&amp;utm_content=" />
          </node>
          <node concept="3Mxwey" id="LH9FcGByXN" role="3MwsjC">
            <ref role="3Mxwex" node="3AMbuf1a7Ob" resolve="version.major" />
          </node>
          <node concept="3Mxwew" id="LH9FcGBz4j" role="3MwsjC">
            <property role="3MwjfP" value="." />
          </node>
          <node concept="3Mxwey" id="LH9FcGBz5p" role="3MwsjC">
            <ref role="3Mxwex" node="3AMbuf1a7Of" resolve="version.minor" />
          </node>
        </node>
        <node concept="NbPM2" id="6Iq8148f_YW" role="HFWMp">
          <node concept="3Mxwew" id="5AfPObSmudR" role="3MwsjC">
            <property role="3MwjfP" value="MPS261" />
          </node>
        </node>
      </node>
      <node concept="NbPM2" id="6Iq8148f_Z0" role="2OjNyQ" />
      <node concept="55IIr" id="6Iq8148f_Z4" role="2EqU2t">
        <node concept="2Ry0Ak" id="6Iq8148f_Z5" role="iGT6I">
          <property role="2Ry0Am" value="workbench" />
          <node concept="2Ry0Ak" id="6Iq8148f_Z6" role="2Ry0An">
            <property role="2Ry0Am" value="mps-icons" />
            <node concept="2Ry0Ak" id="6Iq8148f_Z7" role="2Ry0An">
              <property role="2Ry0Am" value="source" />
              <node concept="2Ry0Ak" id="6Iq8148f_Zc" role="2Ry0An">
                <property role="2Ry0Am" value="splash.png" />
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="1zDKOp" id="6Iq8148f_ZG" role="1xUO3H">
        <node concept="NbPM2" id="4oyKb4mw2ku" role="1xUO3G" />
        <node concept="3_J27D" id="6Iq8148f_ZH" role="1xUO3y">
          <node concept="3Mxwew" id="6Iq8148f_ZN" role="3MwsjC">
            <property role="3MwjfP" value="https://www.jetbrains.com/mps/webhelp/" />
          </node>
        </node>
        <node concept="3_J27D" id="6Iq8148f_ZI" role="1xUO3z">
          <node concept="3Mxwew" id="6Iq8148f_ZM" role="3MwsjC">
            <property role="3MwjfP" value="mps" />
          </node>
        </node>
      </node>
      <node concept="3_J27D" id="5cRJsFB9H19" role="R$TG_">
        <node concept="3Mxwey" id="d_WKSiQCsZ" role="3MwsjC">
          <ref role="3Mxwex" node="d_WKSiP3Fi" resolve="date" />
        </node>
      </node>
      <node concept="NbPM2" id="7GO0VN9rZvQ" role="2Mmf0a">
        <node concept="3Mxwew" id="7GO0VN9rZvR" role="3MwsjC">
          <property role="3MwjfP" value="https://www.jetbrains.com/feedback/feedback.jsp?product=mps" />
        </node>
      </node>
      <node concept="NbPM2" id="6U0n_nYVOoE" role="2gqIGF">
        <node concept="3Mxwew" id="2hO$9EYxvZi" role="3MwsjC">
          <property role="3MwjfP" value="4" />
        </node>
      </node>
      <node concept="3_J27D" id="WbIhNZXCF2" role="3KTYbF">
        <node concept="3Mxwew" id="WbIhNZXCF4" role="3MwsjC">
          <property role="3MwjfP" value="FFFFFF" />
        </node>
      </node>
      <node concept="3_J27D" id="54PfAP0EqnK" role="3KTKoD">
        <node concept="3Mxwew" id="54PfAP0EqnM" role="3MwsjC">
          <property role="3MwjfP" value="FFFFFF" />
        </node>
      </node>
      <node concept="3_J27D" id="2g$3PZTZDBX" role="2gvbiD">
        <node concept="3Mxwew" id="2g$3PZTZDBY" role="3MwsjC">
          <property role="3MwjfP" value="mps" />
        </node>
      </node>
      <node concept="3_J27D" id="5pqe9hgPkjN" role="6lYTd">
        <node concept="3Mxwew" id="5pqe9hgPkjP" role="3MwsjC">
          <property role="3MwjfP" value="JetBrains" />
        </node>
      </node>
      <node concept="3ZAF1B" id="3AMbuf6qfk0" role="3ZAC$U">
        <node concept="3_J27D" id="3AMbuf6qfk1" role="3ZAF1W">
          <node concept="3Mxwey" id="3AMbuf6qfkj" role="3MwsjC">
            <ref role="3Mxwex" node="3AMbuf1a7Ob" resolve="version.major" />
          </node>
        </node>
        <node concept="3_J27D" id="3AMbuf6qfk3" role="3ZAF13">
          <node concept="3Mxwey" id="3AMbuf6qfkl" role="3MwsjC">
            <ref role="3Mxwex" node="3AMbuf1a7Of" resolve="version.minor" />
          </node>
        </node>
        <node concept="NbPM2" id="3AMbuf6qfk5" role="3ZAF12">
          <node concept="3Mxwey" id="3AMbuf6qfkn" role="3MwsjC">
            <ref role="3Mxwex" node="3AMbuf1N5Oy" resolve="version.bugfixNr" />
          </node>
        </node>
        <node concept="NbPM2" id="3AMbuf6qfk7" role="3ZAF11" />
      </node>
      <node concept="2pNNFK" id="4Nc8eEDY$eW" role="27hc03">
        <property role="2pNNFO" value="youtrack" />
        <property role="qg3DV" value="true" />
        <node concept="2pNUuL" id="4Nc8eEDY$fk" role="2pNNFR">
          <property role="2pNUuO" value="url" />
          <node concept="2pMdtt" id="4Nc8eEDY$fE" role="2pMdts">
            <property role="2pMdty" value="https://youtrack.jetbrains.com/newissue?project=MPS" />
          </node>
          <node concept="2pMdtz" id="4Nc8eEDY$fR" role="2pMdts">
            <property role="2pMiwq" value="amp" />
          </node>
          <node concept="2pMdtt" id="4Nc8eEDY$fV" role="2pMdts">
            <property role="2pMdty" value="clearDraft=true" />
          </node>
          <node concept="2pMdtz" id="4Nc8eEDY$g1" role="2pMdts">
            <property role="2pMiwq" value="amp" />
          </node>
          <node concept="2pMdtt" id="4Nc8eEDY$g7" role="2pMdts">
            <property role="2pMdty" value="description=$DESCR" />
          </node>
        </node>
      </node>
      <node concept="55IIr" id="3uFtPhwkcp" role="1hH5nN">
        <node concept="2Ry0Ak" id="3uFtPhwkcu" role="iGT6I">
          <property role="2Ry0Am" value="workbench" />
          <node concept="2Ry0Ak" id="3uFtPhwkcz" role="2Ry0An">
            <property role="2Ry0Am" value="mps-icons" />
            <node concept="2Ry0Ak" id="3uFtPhwkcC" role="2Ry0An">
              <property role="2Ry0Am" value="source" />
              <node concept="2Ry0Ak" id="3uFtPhwkcH" role="2Ry0An">
                <property role="2Ry0Am" value="mps.svg" />
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="55IIr" id="3uFtPhwkcJ" role="1hH5mY">
        <node concept="2Ry0Ak" id="3uFtPhwkcO" role="iGT6I">
          <property role="2Ry0Am" value="workbench" />
          <node concept="2Ry0Ak" id="3uFtPhwkcT" role="2Ry0An">
            <property role="2Ry0Am" value="mps-icons" />
            <node concept="2Ry0Ak" id="3uFtPhwkcY" role="2Ry0An">
              <property role="2Ry0Am" value="source" />
              <node concept="2Ry0Ak" id="3uFtPhwkd3" role="2Ry0An">
                <property role="2Ry0Am" value="mps_16.svg" />
              </node>
            </node>
          </node>
        </node>
      </node>
    </node>
    <node concept="3jsGME" id="3yx5FXANrTm" role="3989C9">
      <property role="TrG5h" value="mps-tips" />
      <node concept="3jnLDQ" id="3yx5FXANrUV" role="3jmSa1">
        <node concept="55IIr" id="3yx5FXANrUW" role="U0IfZ">
          <node concept="2Ry0Ak" id="3yx5FXANrV2" role="iGT6I">
            <property role="2Ry0Am" value="workbench" />
            <node concept="2Ry0Ak" id="3yx5FXANrV7" role="2Ry0An">
              <property role="2Ry0Am" value="mps-tips" />
              <node concept="2Ry0Ak" id="3yx5FXANrVc" role="2Ry0An">
                <property role="2Ry0Am" value="source" />
                <node concept="2Ry0Ak" id="3yx5FXANrVh" role="2Ry0An">
                  <property role="2Ry0Am" value="tips" />
                </node>
              </node>
            </node>
          </node>
        </node>
      </node>
    </node>
    <node concept="2kB4xC" id="d_WKSiP3Fi" role="1l3spd">
      <property role="TrG5h" value="date" />
      <node concept="hHN3E" id="d_WKSiP3Fj" role="aVJcv">
        <property role="hHN3Y" value="yyyyMMdd" />
      </node>
    </node>
    <node concept="2kB4xC" id="bgY2XVZRUt" role="1l3spd">
      <property role="TrG5h" value="build.vcs.number" />
      <node concept="aVJcg" id="6hnvgFycl68" role="aVJcv">
        <node concept="NbPM2" id="6hnvgFycl69" role="aVJcq">
          <node concept="3Mxwew" id="6hnvgFycl6a" role="3MwsjC">
            <property role="3MwjfP" value="HEAD" />
          </node>
        </node>
      </node>
    </node>
    <node concept="2kB4xC" id="bgY2XVZRUy" role="1l3spd">
      <property role="TrG5h" value="teamcity.buildConfName" />
      <node concept="aVJcg" id="6hnvgFycl6b" role="aVJcv">
        <node concept="NbPM2" id="6hnvgFycl6c" role="aVJcq">
          <node concept="3Mxwew" id="6hnvgFycl6d" role="3MwsjC">
            <property role="3MwjfP" value="local" />
          </node>
        </node>
      </node>
    </node>
    <node concept="2kB4xC" id="d_WKSiP3Fm" role="1l3spd">
      <property role="TrG5h" value="idea.platform.build.number" />
      <node concept="3SJUkW" id="7i$e6qcbdh3" role="aVJcv">
        <node concept="55IIr" id="7i$e6qcbdh4" role="3SIlUQ">
          <node concept="2Ry0Ak" id="7i$e6qcbdha" role="iGT6I">
            <property role="2Ry0Am" value="lib" />
            <node concept="2Ry0Ak" id="7i$e6qcbdhf" role="2Ry0An">
              <property role="2Ry0Am" value="build.txt" />
            </node>
          </node>
        </node>
      </node>
    </node>
    <node concept="2kB4xC" id="7i$e6qbZNLR" role="1l3spd">
      <property role="TrG5h" value="mps.build.counter" />
      <node concept="aVJcg" id="7i$e6qbZNMg" role="aVJcv">
        <node concept="NbPM2" id="7i$e6qbZNMf" role="aVJcq">
          <node concept="3Mxwew" id="7i$e6qbZNMe" role="3MwsjC">
            <property role="3MwjfP" value="SNAPSHOT" />
          </node>
        </node>
      </node>
    </node>
    <node concept="2kB4xC" id="1DecuqS9hIW" role="1l3spd">
      <property role="TrG5h" value="runtimeBuild" />
      <node concept="hGsBp" id="1DecuqS9jym" role="aVJcv">
        <node concept="55IIr" id="1DecuqS9jyn" role="hGsBm">
          <node concept="2Ry0Ak" id="1DecuqS9jAL" role="iGT6I">
            <property role="2Ry0Am" value="build" />
            <node concept="2Ry0Ak" id="1DecuqS9jD0" role="2Ry0An">
              <property role="2Ry0Am" value="dependencies" />
              <node concept="2Ry0Ak" id="1DecuqS9jEa" role="2Ry0An">
                <property role="2Ry0Am" value="dependencies.properties" />
              </node>
            </node>
          </node>
        </node>
      </node>
    </node>
    <node concept="398rNT" id="3IKDaVZoWUz" role="1l3spd">
      <property role="TrG5h" value="mps_home" />
      <node concept="55IIr" id="3IKDaVZoWU$" role="398pKh" />
    </node>
    <node concept="55IIr" id="3IKDaVZmzS7" role="auvoZ">
      <node concept="2Ry0Ak" id="3IKDaVZn4nf" role="iGT6I">
        <property role="2Ry0Am" value="build" />
      </node>
    </node>
    <node concept="1l3spV" id="3IKDaVZmzS8" role="1l3spN">
      <node concept="398223" id="3IKDaVZn4mX" role="39821P">
        <node concept="3_J27D" id="3IKDaVZn4mY" role="Nbhlr">
          <node concept="3Mxwew" id="3IKDaVZn4mZ" role="3MwsjC">
            <property role="3MwjfP" value="bin" />
          </node>
        </node>
        <node concept="2HvfSZ" id="35zoHQHRZ47" role="39821P">
          <node concept="398BVA" id="3IKDaVZoWUA" role="2HvfZ0">
            <ref role="398BVh" node="3IKDaVZoWUz" resolve="mps_home" />
            <node concept="2Ry0Ak" id="3IKDaVZoWUB" role="iGT6I">
              <property role="2Ry0Am" value="bin" />
            </node>
          </node>
          <node concept="3LWZYq" id="6b3RMotyFHs" role="2HvfZ1">
            <property role="3LWZYl" value="**/*.dll" />
          </node>
          <node concept="3LWZYq" id="5lvEvl1SOan" role="2HvfZ1">
            <property role="3LWZYl" value="**/*.exe" />
          </node>
          <node concept="3LWZYq" id="5lvEvl1SOaq" role="2HvfZ1">
            <property role="3LWZYl" value="**/linux/" />
          </node>
          <node concept="3LWZYq" id="5lvEvl1SOat" role="2HvfZ1">
            <property role="3LWZYl" value="**/mac/" />
          </node>
          <node concept="3LWZYq" id="5lvEvl1SOav" role="2HvfZ1">
            <property role="3LWZYl" value="**/nix/" />
          </node>
          <node concept="3LWZYq" id="5lvEvl1SOax" role="2HvfZ1">
            <property role="3LWZYl" value="**/win/" />
          </node>
        </node>
        <node concept="28u9K_" id="4X_k8I5LKf3" role="39821P">
          <property role="28hIV_" value="Product icon bin/mps.svg is required for ToolBox" />
        </node>
        <node concept="28jJK3" id="4X_k8I5LKdW" role="39821P">
          <node concept="398BVA" id="4X_k8I5LKeb" role="28jJRO">
            <ref role="398BVh" node="3IKDaVZoWUz" resolve="mps_home" />
            <node concept="2Ry0Ak" id="4X_k8I5LKeh" role="iGT6I">
              <property role="2Ry0Am" value="workbench" />
              <node concept="2Ry0Ak" id="4X_k8I5LKem" role="2Ry0An">
                <property role="2Ry0Am" value="mps-icons" />
                <node concept="2Ry0Ak" id="4X_k8I5LKet" role="2Ry0An">
                  <property role="2Ry0Am" value="source" />
                  <node concept="2Ry0Ak" id="4X_k8I5LKey" role="2Ry0An">
                    <property role="2Ry0Am" value="mps.svg" />
                  </node>
                </node>
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="398223" id="3IKDaVZn4n4" role="39821P">
        <node concept="3_J27D" id="3IKDaVZn4n5" role="Nbhlr">
          <node concept="3Mxwew" id="3IKDaVZn4n6" role="3MwsjC">
            <property role="3MwjfP" value="languages" />
          </node>
        </node>
        <node concept="3ygNvl" id="3IKDaVZn4nz" role="39821P">
          <ref role="3ygNvj" node="1diLdO26H79" resolve="languages" />
        </node>
      </node>
      <node concept="398223" id="3IKDaVZn4n8" role="39821P">
        <node concept="3_J27D" id="3IKDaVZn4n9" role="Nbhlr">
          <node concept="3Mxwew" id="3IKDaVZn4na" role="3MwsjC">
            <property role="3MwjfP" value="lib" />
          </node>
        </node>
        <node concept="3ygNvl" id="1diLdO28GLb" role="39821P">
          <ref role="3ygNvj" node="1diLdO26H7f" resolve="lib" />
          <node concept="3LWZYq" id="3wRozBgPjXo" role="1juEy9">
            <property role="3LWZYl" value="jna/" />
          </node>
          <node concept="3LWZYq" id="3E2PPKoUVSw" role="1juEy9">
            <property role="3LWZYl" value="pty4j/" />
          </node>
          <node concept="3LWZYq" id="2jsjUmEuYGz" role="1juEy9">
            <property role="3LWZYl" value="skiko-awt-runtime-all/" />
          </node>
        </node>
        <node concept="3981dx" id="6Iq8148ghaY" role="39821P">
          <node concept="3_J27D" id="6Iq8148ghaZ" role="Nbhlr">
            <node concept="3Mxwew" id="6Iq8148ghb0" role="3MwsjC">
              <property role="3MwjfP" value="branding.jar" />
            </node>
          </node>
          <node concept="1zDrgl" id="6Iq8148gFCu" role="39821P">
            <ref role="1zDrgn" node="6Iq8148fw_a" resolve="JetBrains MPS ${version.major}.${version.minor}" />
          </node>
          <node concept="28jJK3" id="5gyid2dEaaf" role="39821P">
            <node concept="55IIr" id="5gyid2dEaag" role="28jJRO">
              <node concept="2Ry0Ak" id="5gyid2dEaah" role="iGT6I">
                <property role="2Ry0Am" value="workbench" />
                <node concept="2Ry0Ak" id="5gyid2dEaai" role="2Ry0An">
                  <property role="2Ry0Am" value="mps-icons" />
                  <node concept="2Ry0Ak" id="5gyid2dEaaj" role="2Ry0An">
                    <property role="2Ry0Am" value="source" />
                    <node concept="2Ry0Ak" id="5gyid2dEaay" role="2Ry0An">
                      <property role="2Ry0Am" value="splash@2x.png" />
                    </node>
                  </node>
                </node>
              </node>
            </node>
          </node>
          <node concept="28jJK3" id="5gyid2dEabK" role="39821P">
            <node concept="55IIr" id="5gyid2dEabL" role="28jJRO">
              <node concept="2Ry0Ak" id="5gyid2dEabM" role="iGT6I">
                <property role="2Ry0Am" value="workbench" />
                <node concept="2Ry0Ak" id="5gyid2dEabN" role="2Ry0An">
                  <property role="2Ry0Am" value="mps-icons" />
                  <node concept="2Ry0Ak" id="5gyid2dEabO" role="2Ry0An">
                    <property role="2Ry0Am" value="source" />
                    <node concept="2Ry0Ak" id="5gyid2dEaca" role="2Ry0An">
                      <property role="2Ry0Am" value="about@2x.png" />
                    </node>
                  </node>
                </node>
              </node>
            </node>
          </node>
          <node concept="28jJK3" id="5gyid2dEa9F" role="39821P">
            <node concept="55IIr" id="5gyid2dEa9H" role="28jJRO">
              <node concept="2Ry0Ak" id="5gyid2dEa9P" role="iGT6I">
                <property role="2Ry0Am" value="workbench" />
                <node concept="2Ry0Ak" id="5gyid2dEa9U" role="2Ry0An">
                  <property role="2Ry0Am" value="mps-icons" />
                  <node concept="2Ry0Ak" id="5gyid2dEa9Z" role="2Ry0An">
                    <property role="2Ry0Am" value="source" />
                    <node concept="2Ry0Ak" id="5gyid2dEaa4" role="2Ry0An">
                      <property role="2Ry0Am" value="MPS_welcomeScreen@2x.png" />
                    </node>
                  </node>
                </node>
              </node>
            </node>
          </node>
          <node concept="28jJK3" id="4O9pFxPfePa" role="39821P">
            <node concept="55IIr" id="4O9pFxPfePb" role="28jJRO">
              <node concept="2Ry0Ak" id="4O9pFxPfePc" role="iGT6I">
                <property role="2Ry0Am" value="euaMps.html" />
              </node>
            </node>
          </node>
        </node>
        <node concept="20sUq0" id="3yx5FXANrXq" role="39821P">
          <property role="TrG5h" value="mps-tips.jar" />
          <ref role="21GgXK" node="3yx5FXANrTm" resolve="mps-tips" />
        </node>
        <node concept="3981dG" id="7u_tNvPwpfJ" role="39821P">
          <node concept="3_J27D" id="7u_tNvPwpfK" role="Nbhlr">
            <node concept="3Mxwew" id="7u_tNvPwpfL" role="3MwsjC">
              <property role="3MwjfP" value="MPS-src.zip" />
            </node>
          </node>
          <node concept="2HvfSZ" id="35zoHQHRZ4g" role="39821P">
            <node concept="398BVA" id="7u_tNvPwpfP" role="2HvfZ0">
              <ref role="398BVh" node="3IKDaVZoWUz" resolve="mps_home" />
            </node>
            <node concept="3LWZYx" id="7u_tNvPwpfQ" role="2HvfZ1">
              <property role="3LWZYw" value="MPSPlugin/**/*.java" />
            </node>
            <node concept="3LWZYx" id="7u_tNvPwpfR" role="2HvfZ1">
              <property role="3LWZYw" value="core/**/*.java" />
            </node>
            <node concept="3LWZYx" id="7u_tNvPwpfT" role="2HvfZ1">
              <property role="3LWZYw" value="plugins/**/*.java" />
            </node>
            <node concept="3LWZYx" id="7u_tNvPwpfX" role="2HvfZ1">
              <property role="3LWZYw" value="workbench/**/*.java" />
            </node>
            <node concept="3LWZYx" id="7u_tNvPwpfY" role="2HvfZ1">
              <property role="3LWZYw" value="testbench/**/*.java" />
            </node>
            <node concept="3LWZYq" id="7u_tNvPwpfV" role="2HvfZ1">
              <property role="3LWZYl" value="**/sandbox/**" />
            </node>
            <node concept="3LWZYq" id="4qSyqY5XqZq" role="2HvfZ1">
              <property role="3LWZYl" value="**/languages/**" />
            </node>
            <node concept="2$htT0" id="7u_tNvPwpfZ" role="2HvfZ1">
              <property role="2$htTY" value="\5" />
              <property role="2$htTZ" value="(.*)(/|\\)(src|sources|source|source_gen|source-api)(/|\\)(.*)" />
            </node>
          </node>
        </node>
      </node>
      <node concept="398223" id="3IKDaVZn4nc" role="39821P">
        <node concept="3_J27D" id="3IKDaVZn4nd" role="Nbhlr">
          <node concept="3Mxwew" id="3IKDaVZn4ne" role="3MwsjC">
            <property role="3MwjfP" value="license" />
          </node>
        </node>
        <node concept="3ygNvl" id="1aRUp2KiMCG" role="39821P">
          <ref role="3ygNvj" node="1aRUp2KiMC$" resolve="license" />
        </node>
      </node>
      <node concept="3_I8Xc" id="5HYJdC4wszr" role="39821P">
        <ref role="3_I8Xa" node="5HYJdC4wsjv" />
      </node>
      <node concept="398223" id="3IKDaVZn4nh" role="39821P">
        <node concept="3ygNvl" id="y7NRqLFzk1" role="39821P">
          <ref role="3ygNvj" node="1diLdO26H7E" resolve="plugins" />
        </node>
        <node concept="3_I8Xc" id="1SFIfQkx0Yw" role="39821P">
          <ref role="3_I8Xa" node="4EdAnGErOtx" resolve="mps-core" />
        </node>
        <node concept="3_I8Xc" id="6qT2v0r302E" role="39821P">
          <ref role="3_I8Xa" node="6b4RkXS7XdG" resolve="mps-build" />
        </node>
        <node concept="3ygNvl" id="64qbzzU3yHN" role="39821P">
          <ref role="3ygNvj" node="3E9C6pCXzRR" />
        </node>
        <node concept="3_I8Xc" id="6qT2v0r3bj2" role="39821P">
          <ref role="3_I8Xa" node="3vXGXT89g4o" resolve="mps-trove" />
        </node>
        <node concept="3_I8Xc" id="2pZ8abj52Mr" role="39821P">
          <ref role="3_I8Xa" node="6WtY9M1bDOQ" resolve="mps-java" />
        </node>
        <node concept="3_J27D" id="3IKDaVZn4ni" role="Nbhlr">
          <node concept="3Mxwew" id="3IKDaVZn4nj" role="3MwsjC">
            <property role="3MwjfP" value="plugins" />
          </node>
        </node>
        <node concept="3_I8Xc" id="1Z_UwmOKEYK" role="39821P">
          <ref role="3_I8Xa" node="5xfzfY92wJr" resolve="mps-devkit" />
        </node>
        <node concept="3ygNvl" id="1Z_UwmOKF7K" role="39821P">
          <ref role="3ygNvj" node="5xa9wY2vhbF" />
        </node>
        <node concept="3ygNvl" id="6R4QKH$AAFO" role="39821P">
          <ref role="3ygNvj" node="5rNMDvYzen4" />
        </node>
        <node concept="3ygNvl" id="1Z_UwmOKF9V" role="39821P">
          <ref role="3ygNvj" node="5yMuYWFN8P3" />
        </node>
        <node concept="3_I8Xc" id="1Z_UwmOKF0h" role="39821P">
          <ref role="3_I8Xa" node="RJsmGEig2V" resolve="mps-vcs" />
        </node>
        <node concept="3_I8Xc" id="73fHb9hpuxm" role="39821P">
          <ref role="3_I8Xa" node="I6XuqH2zYV" resolve="vcs-git" />
        </node>
        <node concept="3_I8Xc" id="1wq$Llytga7" role="39821P">
          <ref role="3_I8Xa" node="4wxeloVufXE" resolve="mps-git4idea" />
        </node>
        <node concept="3_I8Xc" id="3nGzrDEksX6" role="39821P">
          <ref role="3_I8Xa" node="3nGzrDEfcNJ" resolve="vcs-svn" />
        </node>
        <node concept="3_I8Xc" id="1d6huufKTau" role="39821P">
          <ref role="3_I8Xa" node="5lGJ4TajoPh" resolve="mps-migration" />
        </node>
        <node concept="3_I8Xc" id="1d6huufKTb8" role="39821P">
          <ref role="3_I8Xa" node="6OJi9XVRqKB" resolve="mps-project-migrations" />
        </node>
        <node concept="3_I8Xc" id="4ADTmBwDI5J" role="39821P">
          <ref role="3_I8Xa" node="6Hpa5co69Cc" resolve="mps-tooltips" />
        </node>
        <node concept="3_I8Xc" id="1Z_UwmOKF0$" role="39821P">
          <ref role="3_I8Xa" node="cOLqWIvF0f" resolve="mps-build-ui" />
        </node>
        <node concept="3ygNvl" id="22B44hbKflt" role="39821P">
          <ref role="3ygNvj" node="25y4WSoTpV4" />
        </node>
        <node concept="3ygNvl" id="77D3u1ZVU1Q" role="39821P">
          <ref role="3ygNvj" node="3J16QdQGiiC" />
        </node>
        <node concept="3ygNvl" id="1Z_UwmOKF8S" role="39821P">
          <ref role="3ygNvj" node="5mc7nVumjik" />
        </node>
        <node concept="3_I8Xc" id="6jDaT$jog$F" role="39821P">
          <ref role="3_I8Xa" node="6jDaT$jlWWW" resolve="mps-junit5" />
        </node>
        <node concept="3_I8Xc" id="5wzCg4BNp52" role="39821P">
          <ref role="3_I8Xa" node="6jDaT$jlXhe" resolve="mps-testing" />
        </node>
        <node concept="3ygNvl" id="2BofZ0XdM8N" role="39821P">
          <ref role="3ygNvj" node="6pse5qHNfTZ" />
        </node>
        <node concept="3ygNvl" id="4GrD5cci4Rq" role="39821P">
          <ref role="3ygNvj" node="4GrD5cc9OR8" />
        </node>
        <node concept="3ygNvl" id="1JaUSFUm5YD" role="39821P">
          <ref role="3ygNvj" node="1JaUSFUm4H0" />
        </node>
        <node concept="3ygNvl" id="3SKb_4JEw5N" role="39821P">
          <ref role="3ygNvj" node="3SKb_4JtHPj" />
        </node>
        <node concept="3_I8Xc" id="6bfd1rLMjpH" role="39821P">
          <ref role="3_I8Xa" node="Ye$g8PO953" resolve="mps-kotlin" />
        </node>
        <node concept="3_I8Xc" id="1nTn8MoO75z" role="39821P">
          <ref role="3_I8Xa" node="1nTn8MoO6pf" resolve="mps-ant-make" />
        </node>
        <node concept="3ygNvl" id="X5qzrO30sg" role="39821P">
          <ref role="3ygNvj" node="X5qzrNTLMu" />
        </node>
      </node>
      <node concept="3981dG" id="1CY6j2K5DAo" role="39821P">
        <node concept="3_J27D" id="1CY6j2K5DAp" role="Nbhlr">
          <node concept="3Mxwew" id="1CY6j2K5DAq" role="3MwsjC">
            <property role="3MwjfP" value="samples.zip" />
          </node>
        </node>
        <node concept="398223" id="1CY6j2K5DAr" role="39821P">
          <node concept="3_J27D" id="1CY6j2K5DAs" role="Nbhlr">
            <node concept="3Mxwew" id="1CY6j2K5DAt" role="3MwsjC">
              <property role="3MwjfP" value="MPSSamples" />
            </node>
          </node>
          <node concept="2HvfSZ" id="35zoHQHRZ44" role="39821P">
            <node concept="3LWZYq" id="1T_EcTFZQvM" role="2HvfZ1">
              <property role="3LWZYl" value="**/vcs.xml" />
            </node>
            <node concept="3LWZYq" id="5b4JZ0Ul2Ss" role="2HvfZ1">
              <property role="3LWZYl" value="**/*.history" />
            </node>
            <node concept="55IIr" id="1CY6j2K5DAw" role="2HvfZ0">
              <node concept="2Ry0Ak" id="1CY6j2K5DAx" role="iGT6I">
                <property role="2Ry0Am" value="samples" />
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="1TblL5" id="bgY2XVZK82" role="39821P">
        <node concept="3_J27D" id="bgY2XVZK83" role="1TblL3">
          <node concept="3Mxwew" id="bgY2XVZK85" role="3MwsjC">
            <property role="3MwjfP" value="build.number" />
          </node>
        </node>
        <node concept="1TblLo" id="bgY2XVZK87" role="1TblLl">
          <property role="1TblLn" value="build.number" />
          <node concept="NbPM2" id="bgY2XVZK88" role="1TblLm">
            <node concept="3Mxwey" id="bgY2XVZRUc" role="3MwsjC">
              <ref role="3Mxwex" node="3IKDaVZnAxg" resolve="build.number" />
            </node>
          </node>
        </node>
        <node concept="1TblLo" id="6DMiG0xqdh6" role="1TblLl">
          <property role="1TblLn" value="date" />
          <node concept="NbPM2" id="6DMiG0xqdha" role="1TblLm">
            <node concept="3Mxwey" id="6DMiG0xqdhb" role="3MwsjC">
              <ref role="3Mxwex" node="d_WKSiP3Fi" resolve="date" />
            </node>
          </node>
        </node>
        <node concept="1TblLo" id="bgY2XVZRUe" role="1TblLl">
          <property role="1TblLn" value="revision.number" />
          <node concept="NbPM2" id="bgY2XVZRUf" role="1TblLm">
            <node concept="3Mxwey" id="bgY2XVZRUA" role="3MwsjC">
              <ref role="3Mxwex" node="bgY2XVZRUt" resolve="build.vcs.number" />
            </node>
          </node>
        </node>
        <node concept="1TblLo" id="bgY2XVZRUp" role="1TblLl">
          <property role="1TblLn" value="configuration.name" />
          <node concept="NbPM2" id="bgY2XVZRUq" role="1TblLm">
            <node concept="3Mxwey" id="bgY2XVZRU_" role="3MwsjC">
              <ref role="3Mxwex" node="bgY2XVZRUy" resolve="teamcity.buildConfName" />
            </node>
          </node>
        </node>
        <node concept="1TblLo" id="bgY2XVZRUg" role="1TblLl">
          <property role="1TblLn" value="version" />
          <node concept="NbPM2" id="bgY2XVZRUh" role="1TblLm">
            <node concept="3Mxwey" id="bgY2XVZRUk" role="3MwsjC">
              <ref role="3Mxwex" node="5HVSRHdVf2d" resolve="version" />
            </node>
          </node>
        </node>
        <node concept="1TblLo" id="6DMiG0xqdhc" role="1TblLl">
          <property role="1TblLn" value="idea.platform.build.number" />
          <node concept="NbPM2" id="6DMiG0xqdhd" role="1TblLm">
            <node concept="3Mxwey" id="6DMiG0xqdhg" role="3MwsjC">
              <ref role="3Mxwex" node="d_WKSiP3Fm" resolve="idea.platform.build.number" />
            </node>
          </node>
        </node>
      </node>
      <node concept="28jJK3" id="3$BamnXnUZ_" role="39821P">
        <node concept="1688n2" id="7i$e6qbZNMm" role="28jJR8">
          <property role="1688n3" value=".+" />
          <node concept="NbPM2" id="7i$e6qbZNMo" role="1688n0">
            <node concept="3Mxwey" id="7i$e6qbZNMs" role="3MwsjC">
              <ref role="3Mxwex" node="3IKDaVZnAxg" resolve="build.number" />
            </node>
          </node>
        </node>
        <node concept="55IIr" id="3$BamnXnUZB" role="28jJRO">
          <node concept="2Ry0Ak" id="3$BamnXnV1p" role="iGT6I">
            <property role="2Ry0Am" value="build.txt" />
          </node>
        </node>
      </node>
      <node concept="28jJK3" id="35zoHQHRZ3y" role="39821P">
        <node concept="55IIr" id="3IKDaVZn4nn" role="28jJRO">
          <node concept="2Ry0Ak" id="3IKDaVZn4no" role="iGT6I">
            <property role="2Ry0Am" value="about.txt" />
          </node>
        </node>
      </node>
      <node concept="28jJK3" id="35zoHQHRZ4a" role="39821P">
        <node concept="55IIr" id="zdshbG3g5F" role="28jJRO">
          <node concept="2Ry0Ak" id="zdshbG3g5G" role="iGT6I">
            <property role="2Ry0Am" value="releaseNotes.txt" />
          </node>
        </node>
      </node>
      <node concept="28jJK3" id="35zoHQHRZ3$" role="39821P">
        <node concept="1688n2" id="zdshbG3g5H" role="28jJR8">
          <property role="1688n3" value="\$version\$" />
          <node concept="NbPM2" id="zdshbG3g5I" role="1688n0">
            <node concept="3Mxwey" id="zdshbG3g5J" role="3MwsjC">
              <ref role="3Mxwex" node="5HVSRHdVf2d" resolve="version" />
            </node>
          </node>
        </node>
        <node concept="55IIr" id="3IKDaVZn4nx" role="28jJRO">
          <node concept="2Ry0Ak" id="3IKDaVZn4ny" role="iGT6I">
            <property role="2Ry0Am" value="readme.txt" />
          </node>
        </node>
      </node>
    </node>
    <node concept="2sgV4H" id="2r8mubED$kU" role="1l3spa">
      <ref role="1l3spb" node="3IKDaVZoWUr" resolve="mpsTroveCollections" />
    </node>
    <node concept="2sgV4H" id="1diLdO28GL9" role="1l3spa">
      <ref role="1l3spb" node="1diLdO26mQ6" resolve="mpsStandalone" />
    </node>
    <node concept="2sgV4H" id="4O0hKJpkrbf" role="1l3spa">
      <ref role="1l3spb" node="4O0hKJpjIUQ" resolve="mpsDevKit" />
    </node>
    <node concept="2sgV4H" id="5yMuYWFN8Pn" role="1l3spa">
      <ref role="1l3spb" node="5yMuYWFN8P1" resolve="mpsPlugins" />
    </node>
    <node concept="2sgV4H" id="2pZ8abj52LS" role="1l3spa">
      <ref role="1l3spb" node="6WtY9M1bDN0" resolve="mpsJava" />
    </node>
    <node concept="2sgV4H" id="7mqEF9JEUAQ" role="1l3spa">
      <ref role="1l3spb" node="6pse5qHNfTX" resolve="mpsHttpSupportPlugin" />
    </node>
    <node concept="2sgV4H" id="4GrD5cci4MN" role="1l3spa">
      <ref role="1l3spb" node="4GrD5cc9OPD" resolve="mpsNavigationBar" />
    </node>
    <node concept="2sgV4H" id="5rNMDvYzeoU" role="1l3spa">
      <ref role="1l3spb" node="5rNMDvYzelV" resolve="mpsMakePlugin" />
    </node>
    <node concept="2sgV4H" id="78GwwOvE67V" role="1l3spa">
      <ref role="1l3spb" node="78GwwOvE66s" resolve="mpsBuildUI" />
    </node>
    <node concept="2sgV4H" id="1lMM4owFsOP" role="1l3spa">
      <ref role="1l3spb" node="1lMM4owFq4Y" resolve="mpsVcs" />
    </node>
    <node concept="2sgV4H" id="77ZqjhZbNz3" role="1l3spa">
      <ref role="1l3spb" node="77ZqjhZbLRc" resolve="mpsMigrationCore" />
    </node>
    <node concept="2sgV4H" id="77ZqjhZbNAF" role="1l3spa">
      <ref role="1l3spb" node="77ZqjhZbMC7" resolve="mpsMigration" />
    </node>
    <node concept="2sgV4H" id="4rWmS7H9vSX" role="1l3spa">
      <ref role="1l3spb" node="5mc7nVumjii" resolve="mpsDebuggerPlugin" />
    </node>
    <node concept="2sgV4H" id="22B44hbKflS" role="1l3spa">
      <ref role="1l3spb" node="3J16QdQGiiA" resolve="mpsDiagramEditor" />
    </node>
    <node concept="2sgV4H" id="25y4WSoVuws" role="1l3spa">
      <ref role="1l3spb" node="25y4WSoTpRT" resolve="jetpad" />
    </node>
    <node concept="2sgV4H" id="4rWmS7H9vSZ" role="1l3spa">
      <ref role="1l3spb" node="5xa9wY2vh7j" resolve="mpsExecutionPlugin" />
    </node>
    <node concept="2sgV4H" id="4ADTmBwDI50" role="1l3spa">
      <ref role="1l3spb" node="6Hpa5co69_q" resolve="mpsTooltips" />
    </node>
    <node concept="2sgV4H" id="5wzCg4BNmTs" role="1l3spa">
      <ref role="1l3spb" node="ymnOULAEsd" resolve="mpsTesting" />
    </node>
    <node concept="2sgV4H" id="1JaUSFUm5XG" role="1l3spa">
      <ref role="1l3spb" node="1JaUSFUm4ER" resolve="mpsContextActionsTool" />
    </node>
    <node concept="2sgV4H" id="3SKb_4JEw6$" role="1l3spa">
      <ref role="1l3spb" node="3SKb_4JtHPh" resolve="mpsSpellCheckPlugin" />
    </node>
    <node concept="2sgV4H" id="Ye$g8POb5q" role="1l3spa">
      <ref role="1l3spb" node="1fy59xXo9Yo" resolve="mpsKotlinPlugin" />
    </node>
    <node concept="2sgV4H" id="6I6BoQpnqyE" role="1l3spa">
      <ref role="1l3spb" node="5D1dJ7xWer5" resolve="mpsCore" />
    </node>
    <node concept="2sgV4H" id="1nTn8MoO70v" role="1l3spa">
      <ref role="1l3spb" node="1nTn8MoO6ok" resolve="mpsAntToolsPlugin" />
    </node>
    <node concept="2sgV4H" id="X5qzrO30sf" role="1l3spa">
      <ref role="1l3spb" node="X5qzrNTLMg" resolve="mpsMcpTools" />
    </node>
  </node>
  <node concept="1l3spW" id="6ifcnI8$2iR">
    <property role="2DA0ip" value="../../../../" />
    <property role="3GE5qa" value="common" />
    <property role="TrG5h" value="mpsVcsPlatform" />
    <property role="turDy" value="mpsVcsPlatform.xml" />
    <node concept="2_Ic$z" id="7YkAA_ihElQ" role="3989C9">
      <property role="3fwGa$" value="IntelliJ" />
      <property role="2_Ic$B" value="true" />
      <property role="2_Ic$$" value="true" />
      <property role="TZNOO" value="21" />
      <node concept="3qWCbU" id="7YkAA_ihEsb" role="2_Ic$A">
        <property role="3qWCbO" value="**/*.properties, **/*.xml, **/*.html, **/*.png, **/*.svg, **/*.txt, **/*.ico, **/*.zip, **/*.info" />
      </node>
    </node>
    <node concept="PiPfp" id="7TqXBxc99Im" role="3989C9">
      <property role="TrG5h" value="idea-vcs" />
      <node concept="25yagZ" id="7TqXBxc99Iq" role="PiKyV">
        <node concept="3yqFpY" id="7TqXBxc99Ir" role="25yagT">
          <node concept="3yqFqT" id="7TqXBxc99Is" role="3yqFpW">
            <ref role="3yqFr6" node="4tNwrSpam8q" resolve="lib" />
          </node>
        </node>
      </node>
      <node concept="25yagZ" id="29qIO8rWVaT" role="PiKyV">
        <node concept="3yqFpY" id="29qIO8rWVaU" role="25yagT">
          <node concept="3yqFqT" id="29qIO8rWVaV" role="3yqFpW">
            <ref role="3yqFr6" node="29qIO8qTH80" resolve="lib" />
          </node>
        </node>
      </node>
      <node concept="25yagZ" id="1QfYSW$ddZ4" role="PiKyV">
        <node concept="3yqFpY" id="1QfYSW$ddZ5" role="25yagT">
          <node concept="3yqFqT" id="1QfYSW$ddZ6" role="3yqFpW">
            <ref role="3yqFr6" node="6eCuTcwOvjK" resolve="lib" />
          </node>
        </node>
      </node>
    </node>
    <node concept="398b33" id="1QfYSWzYzGH" role="3989C9">
      <property role="TrG5h" value="vcs-core" />
      <property role="ZpmtF" value="true" />
      <node concept="nCB5N" id="1QfYSWzYzGI" role="nCB5Z">
        <ref role="nCB5Y" node="1FaKCGJSzEy" resolve="mps-kernel" />
      </node>
      <node concept="nCB5N" id="1QfYSWzYzGJ" role="nCB5Z">
        <ref role="nCB5Y" node="3dkXFAFkSFA" resolve="mps-persistence" />
      </node>
      <node concept="2sjeV3" id="1QfYSWzYzGK" role="nCB5Z">
        <ref role="2sjeV2" node="7TqXBxc99Im" resolve="idea-vcs" />
      </node>
      <node concept="398b2D" id="1QfYSWzYzGL" role="398b2p">
        <node concept="398BVA" id="1QfYSWzYzGM" role="398b2C">
          <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
          <node concept="2Ry0Ak" id="1QfYSWzYzGN" role="iGT6I">
            <property role="2Ry0Am" value="plugins" />
            <node concept="2Ry0Ak" id="1QfYSWzYzGO" role="2Ry0An">
              <property role="2Ry0Am" value="mps-vcs" />
              <node concept="2Ry0Ak" id="1QfYSWzYzGP" role="2Ry0An">
                <property role="2Ry0Am" value="vcs-core" />
              </node>
            </node>
          </node>
        </node>
        <node concept="nFU4i" id="1QfYSWzYzGQ" role="nFU4p">
          <property role="nFU4j" value="modules/jetbrains.mps.ide.vcs.core/source_gen" />
          <property role="3LZaj6" value="4zlO3QTanjS/source" />
        </node>
        <node concept="nFU4i" id="1QfYSWzYzGR" role="nFU4p">
          <property role="nFU4j" value="modules/mergehints.runtime/source_gen" />
          <property role="3LZaj6" value="4zlO3QTanjS/source" />
        </node>
      </node>
    </node>
    <node concept="398b33" id="1QfYSWzYzGS" role="3989C9">
      <property role="TrG5h" value="vcs-platform" />
      <property role="ZpmtF" value="true" />
      <node concept="nCB5N" id="1QfYSWzYzGT" role="nCB5Z">
        <ref role="nCB5Y" node="1FaKCGJSzEy" resolve="mps-kernel" />
      </node>
      <node concept="nCB5N" id="1QfYSWzYzGU" role="nCB5Z">
        <ref role="nCB5Y" node="3dkXFAFkSFA" resolve="mps-persistence" />
      </node>
      <node concept="nCB5N" id="1QfYSW$jqqc" role="nCB5Z">
        <ref role="nCB5Y" node="16Vg0jOdbW2" resolve="mps-editor" />
      </node>
      <node concept="nCB5N" id="1QfYSW$ruxa" role="nCB5Z">
        <ref role="nCB5Y" node="16Vg0jOco3P" resolve="mps-platform" />
      </node>
      <node concept="nCB5N" id="1QfYSW$nsIj" role="nCB5Z">
        <ref role="nCB5Y" node="1QfYSWzYzGH" resolve="vcs-core" />
      </node>
      <node concept="2sjeV3" id="1QfYSWzYzGV" role="nCB5Z">
        <ref role="2sjeV2" node="7TqXBxc99Im" resolve="idea-vcs" />
      </node>
      <node concept="398b2D" id="1QfYSWzYzGW" role="398b2p">
        <node concept="398BVA" id="1QfYSWzYzGX" role="398b2C">
          <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
          <node concept="2Ry0Ak" id="1QfYSWzYzGY" role="iGT6I">
            <property role="2Ry0Am" value="plugins" />
            <node concept="2Ry0Ak" id="1QfYSWzYzGZ" role="2Ry0An">
              <property role="2Ry0Am" value="mps-vcs" />
              <node concept="2Ry0Ak" id="1QfYSWzYzH0" role="2Ry0An">
                <property role="2Ry0Am" value="vcs-platform" />
              </node>
            </node>
          </node>
        </node>
        <node concept="nFU4i" id="1QfYSWzYzH1" role="nFU4p">
          <property role="nFU4j" value="solutions/jetbrains.mps.ide.vcs.platform/source_gen" />
          <property role="3LZaj6" value="4zlO3QTanjS/source" />
        </node>
      </node>
    </node>
    <node concept="13uUGR" id="6ifcnI8$2lq" role="1l3spa">
      <ref role="13uUGO" node="6eCuTcwOnJO" resolve="IDEA" />
      <node concept="398BVA" id="6ifcnI8$2lr" role="13uUGP">
        <ref role="398BVh" node="6ifcnI8$2nw" resolve="idea_home" />
      </node>
    </node>
    <node concept="2sgV4H" id="6ifcnI8CUOs" role="1l3spa">
      <ref role="1l3spb" node="6S1jmf0xDFC" resolve="mpsBootstrapCore" />
    </node>
    <node concept="2sgV4H" id="6ifcnI8Boxf" role="1l3spa">
      <ref role="1l3spb" node="5D1dJ7xWer5" resolve="mpsCore" />
    </node>
    <node concept="398rNT" id="6ifcnI8$2nw" role="1l3spd">
      <property role="TrG5h" value="idea_home" />
    </node>
    <node concept="398rNT" id="6ifcnI8$2ke" role="1l3spd">
      <property role="TrG5h" value="mps_home" />
      <node concept="55IIr" id="6ifcnI8$2kf" role="398pKh" />
    </node>
    <node concept="m$_wf" id="I6XuqGYf8K" role="3989C9">
      <property role="m$_wk" value="Git4Idea" />
      <property role="1NdglO" value="true" />
      <node concept="3_J27D" id="I6XuqGYf8M" role="m$_yQ">
        <node concept="3Mxwew" id="I6XuqGYfbF" role="3MwsjC">
          <property role="3MwjfP" value="Git4Idea" />
        </node>
      </node>
      <node concept="3_J27D" id="I6XuqGYf8O" role="m_cZH">
        <node concept="3Mxwew" id="29qIO8p9RYg" role="3MwsjC">
          <property role="3MwjfP" value="vcs-git" />
        </node>
      </node>
      <node concept="3_J27D" id="I6XuqGYf8Q" role="m$_w8">
        <node concept="3Mxwew" id="I6XuqGYgC5" role="3MwsjC">
          <property role="3MwjfP" value="&lt;empty&gt;" />
        </node>
      </node>
    </node>
    <node concept="1E1JtA" id="4wxeloVufXp" role="3989C9">
      <property role="BnDLt" value="true" />
      <property role="TrG5h" value="jetbrains.mps.git4idea.stubs" />
      <property role="3LESm3" value="f57286e3-4e19-4d8d-8045-3900761f6530" />
      <property role="ZpmtF" value="true" />
      <property role="3vZFNd" value="3kCd1ud3JDD/compile_ext" />
      <node concept="55IIr" id="4wxeloVufXj" role="3LF7KH">
        <node concept="2Ry0Ak" id="4wxeloVufXk" role="iGT6I">
          <property role="2Ry0Am" value="plugins" />
          <node concept="2Ry0Ak" id="4wxeloVufXl" role="2Ry0An">
            <property role="2Ry0Am" value="mps-git4idea" />
            <node concept="2Ry0Ak" id="4wxeloVufXm" role="2Ry0An">
              <property role="2Ry0Am" value="stubs" />
              <node concept="2Ry0Ak" id="4wxeloVufXn" role="2Ry0An">
                <property role="2Ry0Am" value="jetbrains.mps.git4idea.stubs.msd" />
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="4wxeloVufXG" role="3bR37C">
        <node concept="3bR9La" id="4wxeloVufXH" role="1SiIV1">
          <property role="3bR36h" value="true" />
          <ref role="3bR37D" node="1ia2VB5guYy" resolve="MPS.IDEA" />
        </node>
      </node>
      <node concept="1SiIV0" id="4wxeloVufXI" role="3bR37C">
        <node concept="3bR9La" id="4wxeloVufXJ" role="1SiIV1">
          <ref role="3bR37D" node="44LXwdzyvTi" resolve="Annotations" />
        </node>
      </node>
      <node concept="1SiIV0" id="29qIO8p7vvH" role="3bR37C">
        <node concept="1BurEX" id="29qIO8p7vvI" role="1SiIV1">
          <node concept="398BVA" id="29qIO8p7vvz" role="1BurEY">
            <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
            <node concept="2Ry0Ak" id="29qIO8p7vv$" role="iGT6I">
              <property role="2Ry0Am" value="plugins" />
              <node concept="2Ry0Ak" id="29qIO8p7vv_" role="2Ry0An">
                <property role="2Ry0Am" value="vcs-git" />
                <node concept="2Ry0Ak" id="29qIO8p7vvA" role="2Ry0An">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="29qIO8p7vvB" role="2Ry0An">
                    <property role="2Ry0Am" value="git4idea-rt.jar" />
                  </node>
                </node>
              </node>
            </node>
          </node>
          <node concept="3yrxFa" id="4obI1fRBAlj" role="2gdwQb">
            <ref role="3yrxFb" node="29qIO8qTH86" />
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="29qIO8p7vvT" role="3bR37C">
        <node concept="1BurEX" id="29qIO8p7vvU" role="1SiIV1">
          <node concept="398BVA" id="29qIO8p7vvJ" role="1BurEY">
            <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
            <node concept="2Ry0Ak" id="29qIO8p7vvK" role="iGT6I">
              <property role="2Ry0Am" value="plugins" />
              <node concept="2Ry0Ak" id="29qIO8p7vvL" role="2Ry0An">
                <property role="2Ry0Am" value="vcs-git" />
                <node concept="2Ry0Ak" id="29qIO8p7vvM" role="2Ry0An">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="29qIO8p7vvN" role="2Ry0An">
                    <property role="2Ry0Am" value="vcs-git.jar" />
                  </node>
                </node>
              </node>
            </node>
          </node>
          <node concept="3yrxFa" id="4obI1fRBAm7" role="2gdwQb">
            <ref role="3yrxFb" node="29qIO8qTH83" />
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="6IrEpWwbDMl" role="3bR37C">
        <node concept="3bR9La" id="6IrEpWwbDMm" role="1SiIV1">
          <property role="3bR36h" value="true" />
          <ref role="3bR37D" node="6IrEpWwbD4R" resolve="jetbrains.mps.vcs.idea.stubs" />
        </node>
      </node>
      <node concept="1SiIV0" id="1mJHWo2Z0vf" role="3bR37C">
        <node concept="3bR9La" id="1mJHWo2Z0vg" role="1SiIV1">
          <ref role="3bR37D" node="uqqfP8JWSl" resolve="MPS.IDEA.Modules" />
        </node>
      </node>
    </node>
    <node concept="1E1JtA" id="6IrEpWwbD4R" role="3989C9">
      <property role="BnDLt" value="true" />
      <property role="TrG5h" value="jetbrains.mps.vcs.idea.stubs" />
      <property role="3LESm3" value="f35cbfcb-ea50-4f20-9d5c-c765fbd8fd3b" />
      <property role="3vZFNd" value="3kCd1ud3JDD/compile_ext" />
      <node concept="55IIr" id="6IrEpWwbD4T" role="3LF7KH">
        <node concept="2Ry0Ak" id="6IrEpWwbDdT" role="iGT6I">
          <property role="2Ry0Am" value="plugins" />
          <node concept="2Ry0Ak" id="6IrEpWwbDhv" role="2Ry0An">
            <property role="2Ry0Am" value="mps-vcs" />
            <node concept="2Ry0Ak" id="6IrEpWwbD_v" role="2Ry0An">
              <property role="2Ry0Am" value="vcs-core" />
              <node concept="2Ry0Ak" id="6IrEpWwbDC0" role="2Ry0An">
                <property role="2Ry0Am" value="modules" />
                <node concept="2Ry0Ak" id="6IrEpWwbDDs" role="2Ry0An">
                  <property role="2Ry0Am" value="jetbrains.mps.vcs.idea.stubs" />
                  <node concept="2Ry0Ak" id="6IrEpWwbDH2" role="2Ry0An">
                    <property role="2Ry0Am" value="jetbrains.mps.vcs.idea.stubs.msd" />
                  </node>
                </node>
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="6IrEpWwbDJx" role="3bR37C">
        <node concept="3bR9La" id="6IrEpWwbDJy" role="1SiIV1">
          <ref role="3bR37D" node="1ia2VB5guYy" resolve="MPS.IDEA" />
        </node>
      </node>
      <node concept="1SiIV0" id="1K96vnVrmDt" role="3bR37C">
        <node concept="3bR9La" id="1K96vnVrmDu" role="1SiIV1">
          <ref role="3bR37D" node="uqqfP8JWSl" resolve="MPS.IDEA.Modules" />
        </node>
      </node>
      <node concept="1SiIV0" id="Rwku8tKl1A" role="3bR37C">
        <node concept="1BurEX" id="Rwku8tKl1B" role="1SiIV1">
          <node concept="398BVA" id="Rwku8tKl1y" role="1BurEY">
            <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
            <node concept="2Ry0Ak" id="Rwku8tKl1z" role="iGT6I">
              <property role="2Ry0Am" value="lib" />
              <node concept="2Ry0Ak" id="Rwku8tKl1_" role="2Ry0An">
                <property role="2Ry0Am" value="intellij.platform.vcs.dvcs.impl.jar" />
              </node>
            </node>
          </node>
          <node concept="3yrxFa" id="7P65mQ$0m5x" role="2gdwQb">
            <ref role="3yrxFb" node="7P65mQ$0m74" />
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="Rwku8tKl1G" role="3bR37C">
        <node concept="1BurEX" id="Rwku8tKl1H" role="1SiIV1">
          <node concept="398BVA" id="Rwku8tKl1C" role="1BurEY">
            <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
            <node concept="2Ry0Ak" id="Rwku8tKl1D" role="iGT6I">
              <property role="2Ry0Am" value="lib" />
              <node concept="2Ry0Ak" id="Rwku8tKl1F" role="2Ry0An">
                <property role="2Ry0Am" value="intellij.platform.vcs.dvcs.impl.shared.jar" />
              </node>
            </node>
          </node>
          <node concept="3yrxFa" id="7P65mQ$dADe" role="2gdwQb">
            <ref role="3yrxFb" node="7P65mQ$dAD6" />
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="Rwku8tKl1M" role="3bR37C">
        <node concept="1BurEX" id="Rwku8tKl1N" role="1SiIV1">
          <node concept="398BVA" id="Rwku8tKl1I" role="1BurEY">
            <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
            <node concept="2Ry0Ak" id="Rwku8tKl1J" role="iGT6I">
              <property role="2Ry0Am" value="lib" />
              <node concept="2Ry0Ak" id="Rwku8tKl1L" role="2Ry0An">
                <property role="2Ry0Am" value="intellij.platform.vcs.dvcs.jar" />
              </node>
            </node>
          </node>
          <node concept="3yrxFa" id="7P65mQ$dAEL" role="2gdwQb">
            <ref role="3yrxFb" node="7P65mQ$dADb" />
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="Rwku8tKl1S" role="3bR37C">
        <node concept="1BurEX" id="Rwku8tKl1T" role="1SiIV1">
          <node concept="398BVA" id="Rwku8tKl1O" role="1BurEY">
            <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
            <node concept="2Ry0Ak" id="Rwku8tKl1P" role="iGT6I">
              <property role="2Ry0Am" value="lib" />
              <node concept="2Ry0Ak" id="Rwku8tKl1R" role="2Ry0An">
                <property role="2Ry0Am" value="intellij.platform.vcs.impl.exec.jar" />
              </node>
            </node>
          </node>
          <node concept="3yrxFa" id="7P65mQ$dUAa" role="2gdwQb">
            <ref role="3yrxFb" node="7P65mQ$dU_Y" />
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="Rwku8tKl1Y" role="3bR37C">
        <node concept="1BurEX" id="Rwku8tKl1Z" role="1SiIV1">
          <node concept="398BVA" id="Rwku8tKl1U" role="1BurEY">
            <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
            <node concept="2Ry0Ak" id="Rwku8tKl1V" role="iGT6I">
              <property role="2Ry0Am" value="lib" />
              <node concept="2Ry0Ak" id="Rwku8tKl1X" role="2Ry0An">
                <property role="2Ry0Am" value="intellij.platform.vcs.impl.frontend.jar" />
              </node>
            </node>
          </node>
          <node concept="3yrxFa" id="7P65mQ$dUBH" role="2gdwQb">
            <ref role="3yrxFb" node="7P65mQ$dUA1" />
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="Rwku8tKl24" role="3bR37C">
        <node concept="1BurEX" id="Rwku8tKl25" role="1SiIV1">
          <node concept="398BVA" id="Rwku8tKl20" role="1BurEY">
            <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
            <node concept="2Ry0Ak" id="Rwku8tKl21" role="iGT6I">
              <property role="2Ry0Am" value="lib" />
              <node concept="2Ry0Ak" id="Rwku8tKl23" role="2Ry0An">
                <property role="2Ry0Am" value="intellij.platform.vcs.impl.jar" />
              </node>
            </node>
          </node>
          <node concept="3yrxFa" id="7P65mQ$dUDg" role="2gdwQb">
            <ref role="3yrxFb" node="7P65mQ$dU_V" />
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="Rwku8tKl2a" role="3bR37C">
        <node concept="1BurEX" id="Rwku8tKl2b" role="1SiIV1">
          <node concept="398BVA" id="Rwku8tKl26" role="1BurEY">
            <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
            <node concept="2Ry0Ak" id="Rwku8tKl27" role="iGT6I">
              <property role="2Ry0Am" value="lib" />
              <node concept="2Ry0Ak" id="Rwku8tKl29" role="2Ry0An">
                <property role="2Ry0Am" value="intellij.platform.vcs.impl.lang.actions.jar" />
              </node>
            </node>
          </node>
          <node concept="3yrxFa" id="7P65mQ$dUEN" role="2gdwQb">
            <ref role="3yrxFb" node="7P65mQ$dUA7" />
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="Rwku8tKl2g" role="3bR37C">
        <node concept="1BurEX" id="Rwku8tKl2h" role="1SiIV1">
          <node concept="398BVA" id="Rwku8tKl2c" role="1BurEY">
            <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
            <node concept="2Ry0Ak" id="Rwku8tKl2d" role="iGT6I">
              <property role="2Ry0Am" value="lib" />
              <node concept="2Ry0Ak" id="Rwku8tKl2f" role="2Ry0An">
                <property role="2Ry0Am" value="intellij.platform.vcs.impl.lang.jar" />
              </node>
            </node>
          </node>
          <node concept="3yrxFa" id="7P65mQ$dUGm" role="2gdwQb">
            <ref role="3yrxFb" node="7P65mQ$dUA4" />
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="Rwku8tKl2m" role="3bR37C">
        <node concept="1BurEX" id="Rwku8tKl2n" role="1SiIV1">
          <node concept="398BVA" id="Rwku8tKl2i" role="1BurEY">
            <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
            <node concept="2Ry0Ak" id="Rwku8tKl2j" role="iGT6I">
              <property role="2Ry0Am" value="lib" />
              <node concept="2Ry0Ak" id="Rwku8tKl2l" role="2Ry0An">
                <property role="2Ry0Am" value="intellij.platform.vcs.impl.shared.jar" />
              </node>
            </node>
          </node>
          <node concept="3yrxFa" id="7P65mQ$eeB7" role="2gdwQb">
            <ref role="3yrxFb" node="7P65mQ$eeAS" />
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="Rwku8tKl2s" role="3bR37C">
        <node concept="1BurEX" id="Rwku8tKl2t" role="1SiIV1">
          <node concept="398BVA" id="Rwku8tKl2o" role="1BurEY">
            <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
            <node concept="2Ry0Ak" id="Rwku8tKl2p" role="iGT6I">
              <property role="2Ry0Am" value="lib" />
              <node concept="2Ry0Ak" id="Rwku8tKl2r" role="2Ry0An">
                <property role="2Ry0Am" value="intellij.platform.vcs.log.graph.impl.jar" />
              </node>
            </node>
          </node>
          <node concept="3yrxFa" id="7P65mQ$eeCE" role="2gdwQb">
            <ref role="3yrxFb" node="7P65mQ$eeAY" />
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="Rwku8tKl2y" role="3bR37C">
        <node concept="1BurEX" id="Rwku8tKl2z" role="1SiIV1">
          <node concept="398BVA" id="Rwku8tKl2u" role="1BurEY">
            <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
            <node concept="2Ry0Ak" id="Rwku8tKl2v" role="iGT6I">
              <property role="2Ry0Am" value="lib" />
              <node concept="2Ry0Ak" id="Rwku8tKl2x" role="2Ry0An">
                <property role="2Ry0Am" value="intellij.platform.vcs.log.graph.jar" />
              </node>
            </node>
          </node>
          <node concept="3yrxFa" id="7P65mQ$eeEd" role="2gdwQb">
            <ref role="3yrxFb" node="7P65mQ$eeB1" />
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="Rwku8tKl2C" role="3bR37C">
        <node concept="1BurEX" id="Rwku8tKl2D" role="1SiIV1">
          <node concept="398BVA" id="Rwku8tKl2$" role="1BurEY">
            <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
            <node concept="2Ry0Ak" id="Rwku8tKl2_" role="iGT6I">
              <property role="2Ry0Am" value="lib" />
              <node concept="2Ry0Ak" id="Rwku8tKl2B" role="2Ry0An">
                <property role="2Ry0Am" value="intellij.platform.vcs.log.impl.jar" />
              </node>
            </node>
          </node>
          <node concept="3yrxFa" id="7P65mQ$eeFK" role="2gdwQb">
            <ref role="3yrxFb" node="7P65mQ$eeB4" />
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="Rwku8tKl2I" role="3bR37C">
        <node concept="1BurEX" id="Rwku8tKl2J" role="1SiIV1">
          <node concept="398BVA" id="Rwku8tKl2E" role="1BurEY">
            <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
            <node concept="2Ry0Ak" id="Rwku8tKl2F" role="iGT6I">
              <property role="2Ry0Am" value="lib" />
              <node concept="2Ry0Ak" id="Rwku8tKl2H" role="2Ry0An">
                <property role="2Ry0Am" value="intellij.platform.vcs.log.jar" />
              </node>
            </node>
          </node>
          <node concept="3yrxFa" id="7P65mQ$eeHj" role="2gdwQb">
            <ref role="3yrxFb" node="7P65mQ$eeIQ" />
          </node>
        </node>
      </node>
    </node>
    <node concept="m$_wf" id="4wxeloVufXr" role="3989C9">
      <property role="m$_wk" value="jetbrains.mps.git4idea.stubs" />
      <node concept="m$_yC" id="4wxeloV$CRd" role="m$_yJ">
        <ref role="m$_y1" node="I6XuqGYf8K" resolve="Git4Idea" />
      </node>
      <node concept="3_J27D" id="4wxeloVufXs" role="m$_yQ">
        <node concept="3Mxwew" id="4wxeloVufXt" role="3MwsjC">
          <property role="3MwjfP" value="MPS Git integration - stubs" />
        </node>
      </node>
      <node concept="3_J27D" id="4wxeloVufXu" role="m$_w8">
        <node concept="3Mxwey" id="1wq$Llya7bU" role="3MwsjC">
          <ref role="3Mxwex" node="5HVSRHdVf2d" resolve="version" />
        </node>
      </node>
      <node concept="m$_yC" id="4wxeloVufXx" role="m$_yJ">
        <ref role="m$_y1" node="4k71ibbKLe8" resolve="jetbrains.mps.core" />
      </node>
      <node concept="3_J27D" id="4wxeloVufXy" role="m_cZH">
        <node concept="3Mxwew" id="4wxeloVufXz" role="3MwsjC">
          <property role="3MwjfP" value="mps-git4idea" />
        </node>
      </node>
      <node concept="m$_yB" id="4wxeloV_3hA" role="m$_yh">
        <ref role="m$_yA" node="4wxeloVufXp" resolve="jetbrains.mps.git4idea.stubs" />
      </node>
      <node concept="m$_yB" id="6IrEpWwbDQD" role="m$_yh">
        <ref role="m$_yA" node="6IrEpWwbD4R" resolve="jetbrains.mps.vcs.idea.stubs" />
      </node>
    </node>
    <node concept="m$_wf" id="3nGzrDDNo$o" role="3989C9">
      <property role="m$_wk" value="Subversion" />
      <property role="1NdglO" value="true" />
      <node concept="3_J27D" id="3nGzrDDNo$p" role="m$_yQ">
        <node concept="3Mxwew" id="3nGzrDDNo$q" role="3MwsjC">
          <property role="3MwjfP" value="Subversion" />
        </node>
      </node>
      <node concept="3_J27D" id="3nGzrDDNo$r" role="m_cZH">
        <node concept="3Mxwew" id="29qIO8p9S5Q" role="3MwsjC">
          <property role="3MwjfP" value="vcs-svn" />
        </node>
      </node>
      <node concept="3_J27D" id="3nGzrDDNo$t" role="m$_w8">
        <node concept="3Mxwew" id="3nGzrDDNo$u" role="3MwsjC">
          <property role="3MwjfP" value="&lt;empty&gt;" />
        </node>
      </node>
    </node>
    <node concept="55IIr" id="6ifcnI8$2iS" role="auvoZ">
      <node concept="2Ry0Ak" id="6ifcnI8A4QM" role="iGT6I">
        <property role="2Ry0Am" value="build" />
      </node>
    </node>
    <node concept="1l3spV" id="6ifcnI8$2iT" role="1l3spN">
      <node concept="m$_wl" id="3nGzrDEfcNJ" role="39821P">
        <ref role="m_rDy" node="3nGzrDDNo$o" resolve="Subversion" />
        <node concept="pUk6x" id="5peYeZGo8W4" role="pUk7w" />
        <node concept="2HvfSZ" id="3nGzrDDNoFk" role="39821P">
          <node concept="55IIr" id="3nGzrDDNoFl" role="2HvfZ0">
            <node concept="2Ry0Ak" id="3nGzrDDNoFm" role="iGT6I">
              <property role="2Ry0Am" value="plugins" />
              <node concept="2Ry0Ak" id="29qIO8p9Say" role="2Ry0An">
                <property role="2Ry0Am" value="vcs-svn" />
              </node>
            </node>
          </node>
          <node concept="3LWZYq" id="3nGzrDDNoFo" role="2HvfZ1">
            <property role="3LWZYl" value="**/*.zip" />
          </node>
        </node>
      </node>
      <node concept="m$_wl" id="I6XuqH2zYV" role="39821P">
        <ref role="m_rDy" node="I6XuqGYf8K" resolve="Git4Idea" />
        <node concept="pUk6x" id="5peYeZGo8WG" role="pUk7w" />
        <node concept="2HvfSZ" id="35zoHQHRCKa" role="39821P">
          <node concept="55IIr" id="1diLdO26H8g" role="2HvfZ0">
            <node concept="2Ry0Ak" id="1diLdO26H8h" role="iGT6I">
              <property role="2Ry0Am" value="plugins" />
              <node concept="2Ry0Ak" id="29qIO8p9Seg" role="2Ry0An">
                <property role="2Ry0Am" value="vcs-git" />
              </node>
            </node>
          </node>
          <node concept="3LWZYq" id="1diLdO26H8f" role="2HvfZ1">
            <property role="3LWZYl" value="**/*.zip" />
          </node>
        </node>
      </node>
      <node concept="m$_wl" id="4wxeloVufXE" role="39821P">
        <ref role="m_rDy" node="4wxeloVufXr" resolve="jetbrains.mps.git4idea.stubs" />
        <node concept="398223" id="GF9IugXSs8" role="39821P">
          <node concept="3_J27D" id="GF9IugXSs9" role="Nbhlr">
            <node concept="3Mxwew" id="GF9IugXSti" role="3MwsjC">
              <property role="3MwjfP" value="languages" />
            </node>
          </node>
          <node concept="L2wRC" id="GF9IugXStk" role="39821P">
            <ref role="L2wRA" node="4wxeloVufXp" resolve="jetbrains.mps.git4idea.stubs" />
            <node concept="3yLZsm" id="GF9IugXSvy" role="3yL2VB">
              <property role="3yLZsk" value="../../vcs-git/lib/vcs-git.jar" />
              <node concept="398BVA" id="GF9IugYBPZ" role="3yLZsn">
                <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
                <node concept="2Ry0Ak" id="GF9IugYBQ5" role="iGT6I">
                  <property role="2Ry0Am" value="plugins" />
                  <node concept="2Ry0Ak" id="GF9IugYBQ6" role="2Ry0An">
                    <property role="2Ry0Am" value="vcs-git" />
                    <node concept="2Ry0Ak" id="GF9IugYBQ7" role="2Ry0An">
                      <property role="2Ry0Am" value="lib" />
                      <node concept="2Ry0Ak" id="29qIO8pc8h5" role="2Ry0An">
                        <property role="2Ry0Am" value="vcs-git.jar" />
                      </node>
                    </node>
                  </node>
                </node>
              </node>
            </node>
            <node concept="3yLZsm" id="GF9IugZbc$" role="3yL2VB">
              <property role="3yLZsk" value="../../vcs-git/lib/git4idea-rt.jar" />
              <node concept="398BVA" id="GF9IugZbc_" role="3yLZsn">
                <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
                <node concept="2Ry0Ak" id="GF9IugZbcA" role="iGT6I">
                  <property role="2Ry0Am" value="plugins" />
                  <node concept="2Ry0Ak" id="GF9IugZbcB" role="2Ry0An">
                    <property role="2Ry0Am" value="vcs-git" />
                    <node concept="2Ry0Ak" id="GF9IugZbcC" role="2Ry0An">
                      <property role="2Ry0Am" value="lib" />
                      <node concept="2Ry0Ak" id="GF9IugZbcD" role="2Ry0An">
                        <property role="2Ry0Am" value="git4idea-rt.jar" />
                      </node>
                    </node>
                  </node>
                </node>
              </node>
            </node>
          </node>
          <node concept="L2wRC" id="7LifPhc7_7k" role="39821P">
            <ref role="L2wRA" node="6IrEpWwbD4R" resolve="jetbrains.mps.vcs.idea.stubs" />
            <node concept="3yLZsm" id="7LifPhc7AmN" role="3yL2VB">
              <property role="3yLZsk" value="/lib/intellij.platform.vcs.impl.jar" />
              <node concept="398BVA" id="7LifPhc7An8" role="3yLZsn">
                <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
                <node concept="2Ry0Ak" id="7LifPhc7Anv" role="iGT6I">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="Rwku8tK5Yb" role="2Ry0An">
                    <property role="2Ry0Am" value="intellij.platform.vcs.impl.jar" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3yLZsm" id="7LifPhc7Ap4" role="3yL2VB">
              <property role="3yLZsk" value="/lib/intellij.platform.vcs.dvcs.impl.jar" />
              <node concept="398BVA" id="7LifPhc7Ap5" role="3yLZsn">
                <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
                <node concept="2Ry0Ak" id="7LifPhc7Ap6" role="iGT6I">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="Rwku8tK67X" role="2Ry0An">
                    <property role="2Ry0Am" value="intellij.platform.vcs.dvcs.impl.jar" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3yLZsm" id="7LifPhc7Ap8" role="3yL2VB">
              <property role="3yLZsk" value="/lib/intellij.platform.vcs.dvcs.impl.shared.jar" />
              <node concept="398BVA" id="7LifPhc7Ap9" role="3yLZsn">
                <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
                <node concept="2Ry0Ak" id="7LifPhc7Apa" role="iGT6I">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="Rwku8tK6nd" role="2Ry0An">
                    <property role="2Ry0Am" value="intellij.platform.vcs.dvcs.impl.shared.jar" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3yLZsm" id="1K96vnVtKFQ" role="3yL2VB">
              <property role="3yLZsk" value="/lib/intellij.platform.vcs.dvcs.jar" />
              <node concept="398BVA" id="1K96vnVtKFR" role="3yLZsn">
                <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
                <node concept="2Ry0Ak" id="1K96vnVtKFS" role="iGT6I">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="Rwku8tK6x1" role="2Ry0An">
                    <property role="2Ry0Am" value="intellij.platform.vcs.dvcs.jar" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3yLZsm" id="1K96vnVtKSc" role="3yL2VB">
              <property role="3yLZsk" value="/lib/intellij.platform.vcs.impl.exec.jar" />
              <node concept="398BVA" id="1K96vnVtKSd" role="3yLZsn">
                <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
                <node concept="2Ry0Ak" id="1K96vnVtKSe" role="iGT6I">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="Rwku8tK6Gl" role="2Ry0An">
                    <property role="2Ry0Am" value="intellij.platform.vcs.impl.exec.jar" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3yLZsm" id="1K96vnVtKYp" role="3yL2VB">
              <property role="3yLZsk" value="/lib/intellij.platform.vcs.impl.frontend.jar" />
              <node concept="398BVA" id="1K96vnVtKYq" role="3yLZsn">
                <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
                <node concept="2Ry0Ak" id="1K96vnVtKYr" role="iGT6I">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="Rwku8tK6Q7" role="2Ry0An">
                    <property role="2Ry0Am" value="intellij.platform.vcs.impl.frontend.jar" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3yLZsm" id="1K96vnVtL3P" role="3yL2VB">
              <property role="3yLZsk" value="/lib/intellij.platform.vcs.impl.lang.actions.jar" />
              <node concept="398BVA" id="1K96vnVtL3Q" role="3yLZsn">
                <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
                <node concept="2Ry0Ak" id="1K96vnVtL3R" role="iGT6I">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="Rwku8tK6ZF" role="2Ry0An">
                    <property role="2Ry0Am" value="intellij.platform.vcs.impl.lang.actions.jar" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3yLZsm" id="1K96vnVtLa2" role="3yL2VB">
              <property role="3yLZsk" value="/lib/intellij.platform.vcs.impl.lang.jar" />
              <node concept="398BVA" id="1K96vnVtLa3" role="3yLZsn">
                <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
                <node concept="2Ry0Ak" id="1K96vnVtLa4" role="iGT6I">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="Rwku8tK79t" role="2Ry0An">
                    <property role="2Ry0Am" value="intellij.platform.vcs.impl.lang.jar" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3yLZsm" id="1K96vnVtLcq" role="3yL2VB">
              <property role="3yLZsk" value="/lib/intellij.platform.vcs.impl.shared.jar" />
              <node concept="398BVA" id="1K96vnVtLcr" role="3yLZsn">
                <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
                <node concept="2Ry0Ak" id="1K96vnVtLcs" role="iGT6I">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="Rwku8tK7gw" role="2Ry0An">
                    <property role="2Ry0Am" value="intellij.platform.vcs.impl.shared.jar" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3yLZsm" id="1K96vnVtLfz" role="3yL2VB">
              <property role="3yLZsk" value="/lib/intellij.platform.vcs.log.graph.impl.jar" />
              <node concept="398BVA" id="1K96vnVtLf$" role="3yLZsn">
                <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
                <node concept="2Ry0Ak" id="1K96vnVtLf_" role="iGT6I">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="Rwku8tK7nz" role="2Ry0An">
                    <property role="2Ry0Am" value="intellij.platform.vcs.log.graph.impl.jar" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3yLZsm" id="1K96vnVtLke" role="3yL2VB">
              <property role="3yLZsk" value="/lib/intellij.platform.vcs.log.graph.jar" />
              <node concept="398BVA" id="1K96vnVtLkf" role="3yLZsn">
                <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
                <node concept="2Ry0Ak" id="1K96vnVtLkg" role="iGT6I">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="Rwku8tK7z7" role="2Ry0An">
                    <property role="2Ry0Am" value="intellij.platform.vcs.log.graph.jar" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3yLZsm" id="1K96vnVtLlP" role="3yL2VB">
              <property role="3yLZsk" value="/lib/intellij.platform.vcs.log.jar" />
              <node concept="398BVA" id="1K96vnVtLlQ" role="3yLZsn">
                <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
                <node concept="2Ry0Ak" id="1K96vnVtLlR" role="iGT6I">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="Rwku8tK7HG" role="2Ry0An">
                    <property role="2Ry0Am" value="intellij.platform.vcs.log.jar" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3yLZsm" id="1K96vnVw7CI" role="3yL2VB">
              <property role="3yLZsk" value="/lib/intellij.platform.vcs.log.impl.jar" />
              <node concept="398BVA" id="1K96vnVw7CJ" role="3yLZsn">
                <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
                <node concept="2Ry0Ak" id="1K96vnVw7CK" role="iGT6I">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="Rwku8tK7OJ" role="2Ry0An">
                    <property role="2Ry0Am" value="intellij.platform.vcs.log.impl.jar" />
                  </node>
                </node>
              </node>
            </node>
          </node>
        </node>
        <node concept="pUk6w" id="GF9IugXSnD" role="pUk7w" />
      </node>
      <node concept="398223" id="1QfYSWzY$Ep" role="39821P">
        <node concept="3_J27D" id="1QfYSWzY$Er" role="Nbhlr">
          <node concept="3Mxwew" id="1QfYSWzY$GM" role="3MwsjC">
            <property role="3MwjfP" value="lib" />
          </node>
        </node>
        <node concept="3981dx" id="1QfYSWzYzJN" role="39821P">
          <node concept="3_J27D" id="1QfYSWzYzJO" role="Nbhlr">
            <node concept="3Mxwew" id="1QfYSWzYzJP" role="3MwsjC">
              <property role="3MwjfP" value="vcs-core.jar" />
            </node>
          </node>
          <node concept="Saw0i" id="1QfYSWzYzJQ" role="39821P">
            <ref role="Saw0g" node="1QfYSWzYzGH" resolve="vcs-core" />
          </node>
        </node>
        <node concept="3981dx" id="1QfYSWzYzJR" role="39821P">
          <node concept="3_J27D" id="1QfYSWzYzJS" role="Nbhlr">
            <node concept="3Mxwew" id="1QfYSWzYzJT" role="3MwsjC">
              <property role="3MwjfP" value="vcs-platform.jar" />
            </node>
          </node>
          <node concept="Saw0i" id="1QfYSWzYzJU" role="39821P">
            <ref role="Saw0g" node="1QfYSWzYzGS" resolve="vcs-platform" />
          </node>
        </node>
      </node>
    </node>
    <node concept="3b7kt6" id="6ifcnI8$31b" role="10PD9s" />
    <node concept="10PD9b" id="6ifcnI8$31C" role="10PD9s" />
    <node concept="398rNT" id="2KA2zfKHNH5" role="1l3spd">
      <property role="TrG5h" value="kotlinc_home" />
      <node concept="398BVA" id="2KA2zfKHNH6" role="398pKh">
        <ref role="398BVh" node="6ifcnI8$2ke" resolve="mps_home" />
        <node concept="2Ry0Ak" id="2KA2zfKHNH7" role="iGT6I">
          <property role="2Ry0Am" value="plugins" />
          <node concept="2Ry0Ak" id="2KA2zfKHNH8" role="2Ry0An">
            <property role="2Ry0Am" value="mps-kotlin" />
            <node concept="2Ry0Ak" id="2KA2zfKHNH9" role="2Ry0An">
              <property role="2Ry0Am" value="kotlinc" />
            </node>
          </node>
        </node>
      </node>
    </node>
  </node>
  <node concept="1l3spW" id="3SKb_4JtHPh">
    <property role="3GE5qa" value="ide.plugins" />
    <property role="TrG5h" value="mpsSpellCheckPlugin" />
    <property role="2DA0ip" value="../../../../" />
    <property role="turDy" value="mpsSpellCheckPlugin.xml" />
    <node concept="10PD9b" id="5fSnYiNjTYP" role="10PD9s" />
    <node concept="2_Ic$z" id="2_gL36dFKNJ" role="3989C9">
      <property role="2_Ic$$" value="true" />
      <property role="TZNOO" value="21" />
    </node>
    <node concept="1E1JtA" id="6k1uIrxXxBO" role="3989C9">
      <property role="BnDLt" value="true" />
      <property role="TrG5h" value="jetbrains.mps.spellchecker.idea.stubs" />
      <property role="3LESm3" value="9979803b-18d3-440b-8a74-99cec41fc78e" />
      <property role="3vZFNd" value="3kCd1ud3JDD/compile_ext" />
      <node concept="398BVA" id="6k1uIrxXxZv" role="3LF7KH">
        <ref role="398BVh" node="3SKb_4Jujfy" resolve="mps_home" />
        <node concept="2Ry0Ak" id="6k1uIrxXy2M" role="iGT6I">
          <property role="2Ry0Am" value="plugins" />
          <node concept="2Ry0Ak" id="6k1uIrxXy64" role="2Ry0An">
            <property role="2Ry0Am" value="mps-spellcheck" />
            <node concept="2Ry0Ak" id="6k1uIrxXy8h" role="2Ry0An">
              <property role="2Ry0Am" value="modules" />
              <node concept="2Ry0Ak" id="6k1uIrxXyau" role="2Ry0An">
                <property role="2Ry0Am" value="jetbrains.mps.spellchecker.idea.stubs" />
                <node concept="2Ry0Ak" id="6k1uIrxXybA" role="2Ry0An">
                  <property role="2Ry0Am" value="jetbrains.mps.spellchecker.idea.stubs.msd" />
                </node>
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="6k1uIrxZbe6" role="3bR37C">
        <node concept="3bR9La" id="6k1uIrxZbe7" role="1SiIV1">
          <ref role="3bR37D" node="1ia2VB5guYy" resolve="MPS.IDEA" />
        </node>
      </node>
      <node concept="1SiIV0" id="409FCzytU4t" role="3bR37C">
        <node concept="1BurEX" id="409FCzytU4u" role="1SiIV1">
          <node concept="398BVA" id="409FCzytU4o" role="1BurEY">
            <ref role="398BVh" node="3SKb_4Jujfy" resolve="mps_home" />
            <node concept="2Ry0Ak" id="409FCzytU4p" role="iGT6I">
              <property role="2Ry0Am" value="plugins" />
              <node concept="2Ry0Ak" id="409FCzytU4q" role="2Ry0An">
                <property role="2Ry0Am" value="grazie" />
                <node concept="2Ry0Ak" id="409FCzytU4r" role="2Ry0An">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="409FCzytU4s" role="2Ry0An">
                    <property role="2Ry0Am" value="grazie.jar" />
                  </node>
                </node>
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="409FCzytU5l" role="3bR37C">
        <node concept="1BurEX" id="409FCzytU5m" role="1SiIV1">
          <node concept="398BVA" id="409FCzytU5g" role="1BurEY">
            <ref role="398BVh" node="3SKb_4Jujfy" resolve="mps_home" />
            <node concept="2Ry0Ak" id="409FCzytU5h" role="iGT6I">
              <property role="2Ry0Am" value="plugins" />
              <node concept="2Ry0Ak" id="409FCzytU5i" role="2Ry0An">
                <property role="2Ry0Am" value="grazie" />
                <node concept="2Ry0Ak" id="409FCzytU5j" role="2Ry0An">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="409FCzytU5k" role="2Ry0An">
                    <property role="2Ry0Am" value="org.jetbrains.intellij.deps.languagetool-languagetool-core.jar" />
                  </node>
                </node>
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="5sFl7Yii4b4" role="3bR37C">
        <node concept="1BurEX" id="5sFl7Yii4b6" role="1SiIV1">
          <node concept="398BVA" id="5sFl7Yii4b8" role="1BurEY">
            <ref role="398BVh" node="3SKb_4Jujfy" resolve="mps_home" />
            <node concept="2Ry0Ak" id="5sFl7Yii4b9" role="iGT6I">
              <property role="2Ry0Am" value="lib" />
              <node concept="2Ry0Ak" id="5sFl7Yii4ba" role="2Ry0An">
                <property role="2Ry0Am" value="intellij.spellchecker.jar" />
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="5sFl7Yii4cL" role="3bR37C">
        <node concept="1BurEX" id="5sFl7Yii4cN" role="1SiIV1">
          <node concept="398BVA" id="5sFl7Yii4cP" role="1BurEY">
            <ref role="398BVh" node="3SKb_4Jujfy" resolve="mps_home" />
            <node concept="2Ry0Ak" id="5sFl7Yii4cQ" role="iGT6I">
              <property role="2Ry0Am" value="lib" />
              <node concept="2Ry0Ak" id="5sFl7Yii4cR" role="2Ry0An">
                <property role="2Ry0Am" value="intellij.spellchecker.xml.jar" />
              </node>
            </node>
          </node>
        </node>
      </node>
    </node>
    <node concept="1E1JtA" id="3SKb_4JujfJ" role="3989C9">
      <property role="BnDLt" value="true" />
      <property role="TrG5h" value="jetbrains.mps.editor.spellcheck" />
      <property role="3LESm3" value="8df3c35e-ad4c-4481-b54b-da424bcb0bc0" />
      <property role="ZpmtF" value="true" />
      <node concept="3rtmxn" id="3SKb_4JEw4x" role="3bR31x">
        <node concept="3LXTmp" id="3SKb_4JEw4z" role="3rtmxm">
          <node concept="3LWZYx" id="3SKb_4JEw58" role="3LXTna">
            <property role="3LWZYw" value="startup.properties" />
          </node>
          <node concept="398BVA" id="3SKb_4JEw4N" role="3LXTmr">
            <ref role="398BVh" node="3SKb_4Jujfy" resolve="mps_home" />
            <node concept="2Ry0Ak" id="3SKb_4JEw4R" role="iGT6I">
              <property role="2Ry0Am" value="plugins" />
              <node concept="2Ry0Ak" id="3SKb_4JEw4Y" role="2Ry0An">
                <property role="2Ry0Am" value="mps-spellcheck" />
                <node concept="2Ry0Ak" id="3SKb_4JEw51" role="2Ry0An">
                  <property role="2Ry0Am" value="modules" />
                  <node concept="2Ry0Ak" id="3SKb_4JEw5e" role="2Ry0An">
                    <property role="2Ry0Am" value="spellcheck" />
                  </node>
                </node>
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="398BVA" id="3SKb_4JujfR" role="3LF7KH">
        <ref role="398BVh" node="3SKb_4Jujfy" resolve="mps_home" />
        <node concept="2Ry0Ak" id="3SKb_4JujfX" role="iGT6I">
          <property role="2Ry0Am" value="plugins" />
          <node concept="2Ry0Ak" id="3SKb_4Jujg2" role="2Ry0An">
            <property role="2Ry0Am" value="mps-spellcheck" />
            <node concept="2Ry0Ak" id="3SKb_4Jujg7" role="2Ry0An">
              <property role="2Ry0Am" value="modules" />
              <node concept="2Ry0Ak" id="3SKb_4Jujgc" role="2Ry0An">
                <property role="2Ry0Am" value="spellcheck" />
                <node concept="2Ry0Ak" id="3SKb_4Jujgh" role="2Ry0An">
                  <property role="2Ry0Am" value="jetbrains.mps.editor.spellcheck.msd" />
                </node>
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="3SKb_4Jujgj" role="3bR37C">
        <node concept="3bR9La" id="3SKb_4Jujgk" role="1SiIV1">
          <ref role="3bR37D" node="1ia2VB5guYy" resolve="MPS.IDEA" />
        </node>
      </node>
      <node concept="1SiIV0" id="3SKb_4Jujgl" role="3bR37C">
        <node concept="3bR9La" id="3SKb_4Jujgm" role="1SiIV1">
          <ref role="3bR37D" node="1TaHNgiIbJ$" resolve="jetbrains.mps.ide.editor" />
        </node>
      </node>
      <node concept="1SiIV0" id="3SKb_4Jujgn" role="3bR37C">
        <node concept="3bR9La" id="3SKb_4Jujgo" role="1SiIV1">
          <ref role="3bR37D" node="1TaHNgiIbIZ" resolve="MPS.Editor" />
        </node>
      </node>
      <node concept="1SiIV0" id="3SKb_4Jujgp" role="3bR37C">
        <node concept="3bR9La" id="3SKb_4Jujgq" role="1SiIV1">
          <ref role="3bR37D" node="1TaHNgiIbJb" resolve="MPS.Platform" />
        </node>
      </node>
      <node concept="1BupzO" id="3SKb_4JujgB" role="3bR31x">
        <property role="3ZfqAx" value="models" />
        <property role="1Hdu6h" value="true" />
        <property role="1HemKv" value="true" />
        <node concept="3LXTmp" id="3SKb_4JujgC" role="1HemKq">
          <node concept="398BVA" id="3SKb_4Jujgr" role="3LXTmr">
            <ref role="398BVh" node="3SKb_4Jujfy" resolve="mps_home" />
            <node concept="2Ry0Ak" id="3SKb_4Jujgs" role="iGT6I">
              <property role="2Ry0Am" value="plugins" />
              <node concept="2Ry0Ak" id="3SKb_4Jujgt" role="2Ry0An">
                <property role="2Ry0Am" value="mps-spellcheck" />
                <node concept="2Ry0Ak" id="3SKb_4Jujgu" role="2Ry0An">
                  <property role="2Ry0Am" value="modules" />
                  <node concept="2Ry0Ak" id="3SKb_4Jujgv" role="2Ry0An">
                    <property role="2Ry0Am" value="spellcheck" />
                    <node concept="2Ry0Ak" id="3SKb_4Jujgw" role="2Ry0An">
                      <property role="2Ry0Am" value="models" />
                    </node>
                  </node>
                </node>
              </node>
            </node>
          </node>
          <node concept="3qWCbU" id="3SKb_4JujgD" role="3LXTna">
            <property role="3qWCbO" value="**/*.mps, **/*.mpsr, **/.model" />
          </node>
        </node>
      </node>
      <node concept="1SiIV0" id="6k1uIry0O6W" role="3bR37C">
        <node concept="3bR9La" id="6k1uIry0O6X" role="1SiIV1">
          <ref role="3bR37D" node="6k1uIrxXxBO" resolve="jetbrains.mps.spellchecker.idea.stubs" />
        </node>
      </node>
      <node concept="1SiIV0" id="409FCzytU5G" role="3bR37C">
        <node concept="3bR9La" id="409FCzytU5H" role="1SiIV1">
          <ref role="3bR37D" node="7Kfy9QB6L5O" resolve="jetbrains.mps.lang.extension" />
        </node>
      </node>
      <node concept="1SiIV0" id="409FCzytU5I" role="3bR37C">
        <node concept="3bR9La" id="409FCzytU5J" role="1SiIV1">
          <ref role="3bR37D" node="4cWf37BbAnE" resolve="jetbrains.mps.lang.checkedName" />
        </node>
      </node>
    </node>
    <node concept="m$_wf" id="3SKb_4Jujh$" role="3989C9">
      <property role="m$_wk" value="jetbrains.mps.editor.spellcheck" />
      <node concept="3_J27D" id="3SKb_4JujhA" role="m$_yQ">
        <node concept="3Mxwew" id="3SKb_4JutRm" role="3MwsjC">
          <property role="3MwjfP" value="--" />
        </node>
      </node>
      <node concept="3_J27D" id="3SKb_4JujhC" role="m_cZH">
        <node concept="3Mxwew" id="3SKb_4JutRi" role="3MwsjC">
          <property role="3MwjfP" value="mps-spellcheck" />
        </node>
      </node>
      <node concept="3_J27D" id="3SKb_4JujhE" role="m$_w8">
        <node concept="3Mxwew" id="3SKb_4JutRk" role="3MwsjC">
          <property role="3MwjfP" value="--" />
        </node>
      </node>
      <node concept="m$_yB" id="3SKb_4Jujxa" role="m$_yh">
        <ref role="m$_yA" node="3SKb_4JujfJ" resolve="jetbrains.mps.editor.spellcheck" />
      </node>
      <node concept="398BVA" id="3SKb_4Jujxe" role="I30fb">
        <ref role="398BVh" node="3SKb_4Jujfy" resolve="mps_home" />
        <node concept="2Ry0Ak" id="3SKb_4Jujxi" role="iGT6I">
          <property role="2Ry0Am" value="plugins" />
          <node concept="2Ry0Ak" id="3SKb_4Jujxn" role="2Ry0An">
            <property role="2Ry0Am" value="mps-spellcheck" />
            <node concept="2Ry0Ak" id="3SKb_4Jujxs" role="2Ry0An">
              <property role="2Ry0Am" value="META-INF" />
              <node concept="2Ry0Ak" id="3SKb_4Jujxx" role="2Ry0An">
                <property role="2Ry0Am" value="plugin.xml" />
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="m$_yC" id="3SKb_4Jujya" role="m$_yJ">
        <ref role="m$_y1" node="4k71ibbLe59" resolve="com.intellij.modules.mps" />
      </node>
      <node concept="m$_yB" id="7BpZj_OYwor" role="m$_yh">
        <ref role="m$_yA" node="6k1uIrxXxBO" resolve="jetbrains.mps.spellchecker.idea.stubs" />
      </node>
    </node>
    <node concept="13uUGR" id="3SKb_4JujfB" role="1l3spa">
      <ref role="13uUGO" node="6eCuTcwOnJO" resolve="IDEA" />
      <node concept="398BVA" id="3SKb_4JujfC" role="13uUGP">
        <ref role="398BVh" node="3SKb_4Jujfx" resolve="idea_home" />
      </node>
    </node>
    <node concept="2sgV4H" id="3SKb_4JujfD" role="1l3spa">
      <ref role="1l3spb" node="6S1jmf0xDFC" resolve="mpsBootstrapCore" />
    </node>
    <node concept="2sgV4H" id="3SKb_4Jujy4" role="1l3spa">
      <ref role="1l3spb" node="2eDSGe9d1ot" resolve="mpsWorkbench" />
    </node>
    <node concept="398rNT" id="3SKb_4Jujfx" role="1l3spd">
      <property role="TrG5h" value="idea_home" />
    </node>
    <node concept="398rNT" id="3SKb_4Jujfy" role="1l3spd">
      <property role="TrG5h" value="mps_home" />
      <node concept="55IIr" id="3SKb_4Jujfz" role="398pKh" />
    </node>
    <node concept="3b7kt6" id="3SKb_4Jujfu" role="10PD9s" />
    <node concept="55IIr" id="3SKb_4JtHPi" role="auvoZ">
      <node concept="2Ry0Ak" id="3SKb_4Jujfq" role="iGT6I">
        <property role="2Ry0Am" value="build" />
      </node>
    </node>
    <node concept="1l3spV" id="3SKb_4JtHPj" role="1l3spN">
      <node concept="m$_wl" id="3SKb_4JujwY" role="39821P">
        <ref role="m_rDy" node="3SKb_4Jujh$" resolve="jetbrains.mps.editor.spellcheck" />
        <node concept="pUk6w" id="73FqNLcAp2f" role="pUk7w" />
        <node concept="398223" id="73FqNLcustK" role="39821P">
          <node concept="3_J27D" id="73FqNLcustL" role="Nbhlr">
            <node concept="3Mxwew" id="73FqNLcustM" role="3MwsjC">
              <property role="3MwjfP" value="languages" />
            </node>
          </node>
          <node concept="3981dx" id="73FqNLcuu0K" role="39821P">
            <node concept="398223" id="73FqNLcuu0L" role="39821P">
              <node concept="1kK7hY" id="73FqNLcuu0M" role="39821P">
                <ref role="1kK7hZ" node="3SKb_4JujfJ" resolve="jetbrains.mps.editor.spellcheck" />
                <node concept="1cIVw3" id="73FqNLcuu0O" role="3E5mpp">
                  <property role="1cIVw0" value="." />
                </node>
                <node concept="1cIVw3" id="73FqNLcuu0P" role="2JVP1x">
                  <property role="1cIVw0" value="jetbrains.mps.editor.spellcheck.msd" />
                </node>
                <node concept="1cIVw3" id="73FqNLcuu0Q" role="3SGgvt">
                  <property role="1cIVw0" value="jetbrains.mps.editor.spellcheck-src.jar" />
                </node>
              </node>
              <node concept="3_J27D" id="73FqNLcuu0R" role="Nbhlr">
                <node concept="3Mxwew" id="73FqNLcuu0S" role="3MwsjC">
                  <property role="3MwjfP" value="META-INF" />
                </node>
              </node>
            </node>
            <node concept="Saw0i" id="73FqNLcuu0T" role="39821P">
              <ref role="Saw0g" node="3SKb_4JujfJ" resolve="jetbrains.mps.editor.spellcheck" />
            </node>
            <node concept="3LXIA4" id="73FqNLcuu0U" role="39821P">
              <node concept="3LXTmp" id="73FqNLcuumT" role="3LXIA7">
                <node concept="3LWZYx" id="73FqNLcuumU" role="3LXTna">
                  <property role="3LWZYw" value="startup.properties" />
                </node>
                <node concept="398BVA" id="73FqNLcuumV" role="3LXTmr">
                  <ref role="398BVh" node="3SKb_4Jujfy" resolve="mps_home" />
                  <node concept="2Ry0Ak" id="73FqNLcuumW" role="iGT6I">
                    <property role="2Ry0Am" value="plugins" />
                    <node concept="2Ry0Ak" id="73FqNLcuumX" role="2Ry0An">
                      <property role="2Ry0Am" value="mps-spellcheck" />
                      <node concept="2Ry0Ak" id="73FqNLcuumY" role="2Ry0An">
                        <property role="2Ry0Am" value="modules" />
                        <node concept="2Ry0Ak" id="73FqNLcuumZ" role="2Ry0An">
                          <property role="2Ry0Am" value="spellcheck" />
                        </node>
                      </node>
                    </node>
                  </node>
                </node>
              </node>
            </node>
            <node concept="3LXIA4" id="73FqNLcuu0V" role="39821P">
              <node concept="3LXTmp" id="73FqNLcuu0W" role="3LXIA7">
                <node concept="398BVA" id="73FqNLcuun0" role="3LXTmr">
                  <ref role="398BVh" node="3SKb_4Jujfy" resolve="mps_home" />
                  <node concept="2Ry0Ak" id="73FqNLcuun1" role="iGT6I">
                    <property role="2Ry0Am" value="plugins" />
                    <node concept="2Ry0Ak" id="73FqNLcuun2" role="2Ry0An">
                      <property role="2Ry0Am" value="mps-spellcheck" />
                      <node concept="2Ry0Ak" id="73FqNLcuun3" role="2Ry0An">
                        <property role="2Ry0Am" value="modules" />
                        <node concept="2Ry0Ak" id="73FqNLcuun4" role="2Ry0An">
                          <property role="2Ry0Am" value="spellcheck" />
                          <node concept="2Ry0Ak" id="73FqNLcuun5" role="2Ry0An">
                            <property role="2Ry0Am" value="source_gen" />
                          </node>
                        </node>
                      </node>
                    </node>
                  </node>
                </node>
                <node concept="3qWCbU" id="73FqNLcuu0X" role="3LXTna">
                  <property role="3qWCbO" value="**/trace.info, **/exports, **/*.mps, **/checkpoints" />
                </node>
              </node>
            </node>
            <node concept="3_J27D" id="73FqNLcuu0Y" role="Nbhlr">
              <node concept="3Mxwew" id="73FqNLcuu0Z" role="3MwsjC">
                <property role="3MwjfP" value="jetbrains.mps.editor.spellcheck.jar" />
              </node>
            </node>
          </node>
          <node concept="L2wRC" id="73FqNLcK3KW" role="39821P">
            <ref role="L2wRA" node="6k1uIrxXxBO" resolve="jetbrains.mps.spellchecker.idea.stubs" />
            <node concept="3yLZsm" id="409FCzyCPER" role="3yL2VB">
              <property role="3yLZsk" value="/plugins/grazie/lib/org.jetbrains.intellij.deps.languagetool-languagetool-core.jar" />
              <node concept="398BVA" id="409FCzyCPES" role="3yLZsn">
                <ref role="398BVh" node="3SKb_4Jujfy" resolve="mps_home" />
                <node concept="2Ry0Ak" id="409FCzyCPET" role="iGT6I">
                  <property role="2Ry0Am" value="plugins" />
                  <node concept="2Ry0Ak" id="409FCzyCPEU" role="2Ry0An">
                    <property role="2Ry0Am" value="grazie" />
                    <node concept="2Ry0Ak" id="409FCzyCPEV" role="2Ry0An">
                      <property role="2Ry0Am" value="lib" />
                      <node concept="2Ry0Ak" id="409FCzyCQ7n" role="2Ry0An">
                        <property role="2Ry0Am" value="org.jetbrains.intellij.deps.languagetool-languagetool-core.jar" />
                      </node>
                    </node>
                  </node>
                </node>
              </node>
            </node>
            <node concept="3yLZsm" id="3XPS5Tf5kKV" role="3yL2VB">
              <property role="3yLZsk" value="/plugins/grazie/lib/grazie.jar" />
              <node concept="398BVA" id="3XPS5Tf5kKW" role="3yLZsn">
                <ref role="398BVh" node="3SKb_4Jujfy" resolve="mps_home" />
                <node concept="2Ry0Ak" id="3XPS5Tf5kKX" role="iGT6I">
                  <property role="2Ry0Am" value="plugins" />
                  <node concept="2Ry0Ak" id="3XPS5Tf5kKY" role="2Ry0An">
                    <property role="2Ry0Am" value="grazie" />
                    <node concept="2Ry0Ak" id="3XPS5Tf5kKZ" role="2Ry0An">
                      <property role="2Ry0Am" value="lib" />
                      <node concept="2Ry0Ak" id="3XPS5Tf5kLB" role="2Ry0An">
                        <property role="2Ry0Am" value="grazie.jar" />
                      </node>
                    </node>
                  </node>
                </node>
              </node>
            </node>
            <node concept="3yLZsm" id="5sFl7YiiJg2" role="3yL2VB">
              <property role="3yLZsk" value="/lib/intellij.spellchecker.jar" />
              <node concept="398BVA" id="5sFl7YiiJg4" role="3yLZsn">
                <ref role="398BVh" node="3SKb_4Jujfy" resolve="mps_home" />
                <node concept="2Ry0Ak" id="5sFl7YiiJg5" role="iGT6I">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="5sFl7YiiJg6" role="2Ry0An">
                    <property role="2Ry0Am" value="intellij.spellchecker.jar" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3yLZsm" id="5sFl7YiiJi2" role="3yL2VB">
              <property role="3yLZsk" value="/lib/intellij.spellchecker.xml.jar" />
              <node concept="398BVA" id="5sFl7YiiJi4" role="3yLZsn">
                <ref role="398BVh" node="3SKb_4Jujfy" resolve="mps_home" />
                <node concept="2Ry0Ak" id="5sFl7YiiJi5" role="iGT6I">
                  <property role="2Ry0Am" value="lib" />
                  <node concept="2Ry0Ak" id="5sFl7YiiJi6" role="2Ry0An">
                    <property role="2Ry0Am" value="intellij.spellchecker.xml.jar" />
                  </node>
                </node>
              </node>
            </node>
          </node>
          <node concept="3981dx" id="73FqNLcuu10" role="39821P">
            <node concept="398223" id="73FqNLcuu11" role="39821P">
              <node concept="3$exzU" id="73FqNLcuu12" role="39821P">
                <ref role="3$exzV" node="3SKb_4JujfJ" resolve="jetbrains.mps.editor.spellcheck" />
              </node>
              <node concept="3_J27D" id="73FqNLcuu13" role="Nbhlr">
                <node concept="3Mxwew" id="73FqNLcuu14" role="3MwsjC">
                  <property role="3MwjfP" value="module" />
                </node>
              </node>
            </node>
            <node concept="3LXIA4" id="73FqNLcuu15" role="39821P">
              <node concept="3LXTmp" id="73FqNLcuu16" role="3LXIA7">
                <node concept="3LWZYq" id="73FqNLcuu17" role="3LXTna">
                  <property role="3LWZYl" value="**/trace.info" />
                </node>
                <node concept="3LWZYq" id="73FqNLcuu18" role="3LXTna">
                  <property role="3LWZYl" value="**/exports" />
                </node>
                <node concept="3LWZYq" id="73FqNLcuu19" role="3LXTna">
                  <property role="3LWZYl" value="**/checkpoints" />
                </node>
                <node concept="3LWZYq" id="73FqNLcuu1a" role="3LXTna">
                  <property role="3LWZYl" value="**/*.mps" />
                </node>
                <node concept="398BVA" id="73FqNLcuun6" role="3LXTmr">
                  <ref role="398BVh" node="3SKb_4Jujfy" resolve="mps_home" />
                  <node concept="2Ry0Ak" id="73FqNLcuun7" role="iGT6I">
                    <property role="2Ry0Am" value="plugins" />
                    <node concept="2Ry0Ak" id="73FqNLcuun8" role="2Ry0An">
                      <property role="2Ry0Am" value="mps-spellcheck" />
                      <node concept="2Ry0Ak" id="73FqNLcuun9" role="2Ry0An">
                        <property role="2Ry0Am" value="modules" />
                        <node concept="2Ry0Ak" id="73FqNLcuuna" role="2Ry0An">
                          <property role="2Ry0Am" value="spellcheck" />
                          <node concept="2Ry0Ak" id="73FqNLcuunb" role="2Ry0An">
                            <property role="2Ry0Am" value="source_gen" />
                          </node>
                        </node>
                      </node>
                    </node>
                  </node>
                </node>
              </node>
            </node>
            <node concept="3_J27D" id="73FqNLcuu1b" role="Nbhlr">
              <node concept="3Mxwew" id="73FqNLcuu1c" role="3MwsjC">
                <property role="3MwjfP" value="jetbrains.mps.editor.spellcheck-src.jar" />
              </node>
            </node>
          </node>
        </node>
      </node>
    </node>
    <node concept="398rNT" id="2KA2zfKHOZf" role="1l3spd">
      <property role="TrG5h" value="kotlinc_home" />
      <node concept="398BVA" id="2KA2zfKHOZg" role="398pKh">
        <ref role="398BVh" node="3SKb_4Jujfy" resolve="mps_home" />
        <node concept="2Ry0Ak" id="2KA2zfKHOZh" role="iGT6I">
          <property role="2Ry0Am" value="plugins" />
          <node concept="2Ry0Ak" id="2KA2zfKHOZi" role="2Ry0An">
            <property role="2Ry0Am" value="mps-kotlin" />
            <node concept="2Ry0Ak" id="2KA2zfKHOZj" role="2Ry0An">
              <property role="2Ry0Am" value="kotlinc" />
            </node>
          </node>
        </node>
      </node>
    </node>
  </node>
  <node concept="1l3spW" id="1fy59xXo9Yo">
    <property role="2DA0ip" value="../../../../" />
    <property role="3GE5qa" value="ide.plugins" />
    <property role="TrG5h" value="mpsKotlinPlugin" />
    <property role="turDy" value="mpsKotlinPlugin.xml" />
    <node concept="2_Ic$z" id="1fy59xXoadm" role="3989C9">
      <property role="2_Ic$$" value="true" />
      <property role="2_Ic$B" value="true" />
      <property role="2_GNG2" value="1024" />
      <property role="3fwGa$" value="IntelliJ" />
      <property role="TZNOO" value="21" />
      <node concept="3qWCbU" id="1fy59xXoadn" role="2_Ic$A">
        <property role="3qWCbO" value="**/*.properties, **/*.xml, **/*.html, **/*.png, **/*.svg, **/*.txt, **/*.ico, **/*.zip, **/*.info **/*.svg" />
      </node>
    </node>
    <node concept="m$_wf" id="1diEraJ0skp" role="3989C9">
      <property role="m$_wk" value="jetbrains.mps.kotlin" />
      <node concept="3_J27D" id="1diEraJ0skq" role="m$_yQ">
        <node concept="3Mxwew" id="41G9GPckERK" role="3MwsjC">
          <property role="3MwjfP" value="MPS Kotlin" />
        </node>
      </node>
      <node concept="3_J27D" id="1diEraJ0sks" role="m$_w8">
        <node concept="3Mxwey" id="Ye$g8PO9fd" role="3MwsjC">
          <ref role="3Mxwex" node="5HVSRHdVf2d" resolve="version" />
        </node>
      </node>
      <node concept="m$f5U" id="1diEraJ0sku" role="m$_yh">
        <ref role="m$f5T" node="Ye$g8PO8TD" resolve="kotlin" />
      </node>
      <node concept="m$_yC" id="1diEraJ0skv" role="m$_yJ">
        <ref role="m$_y1" node="4k71ibbKLe8" resolve="jetbrains.mps.core" />
      </node>
      <node concept="3_J27D" id="1diEraJ0skw" role="m_cZH">
        <node concept="3Mxwew" id="1diEraJ0skx" role="3MwsjC">
          <property role="3MwjfP" value="mps-kotlin" />
        </node>
      </node>
      <node concept="2iUeEo" id="Ye$g8PO9df" role="2iVFfd">
        <property role="2iUeEt" value="JetBrains" />
        <property role="2iUeEu" value="http://www.jetbrains.com/mps/" />
      </node>
      <node concept="398BVA" id="2ZkYPo6W$fV" role="I30fb">
        <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
        <node concept="2Ry0Ak" id="2ZkYPo6W$gD" role="iGT6I">
          <property role="2Ry0Am" value="META-INF" />
          <node concept="2Ry0Ak" id="2ZkYPo6W$ho" role="2Ry0An">
            <property role="2Ry0Am" value="plugin.xml" />
          </node>
        </node>
      </node>
      <node concept="m$_yC" id="2I9TXtJuZYL" role="m$_yJ">
        <ref role="m$_y1" node="6EN03E8oSte" resolve="jetbrains.mps.ide.make" />
      </node>
    </node>
    <node concept="398b33" id="69s32WJ3enL" role="3989C9">
      <property role="TrG5h" value="kotlinIde" />
      <property role="ZpmtF" value="true" />
      <node concept="2GAZfH" id="1lCcRaoX69G" role="398b2p">
        <node concept="TIC1d" id="1lCcRaoX69H" role="2GAZfG">
          <node concept="398BVA" id="1lCcRaoX69I" role="TIC6M">
            <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
            <node concept="2Ry0Ak" id="1lCcRaoX69J" role="iGT6I">
              <property role="2Ry0Am" value="ide" />
              <node concept="2Ry0Ak" id="1lCcRaoX69K" role="2Ry0An">
                <property role="2Ry0Am" value="jetbrains.mps.kotlin.idePlugin" />
                <node concept="2Ry0Ak" id="1lCcRaoX6aF" role="2Ry0An">
                  <property role="2Ry0Am" value="source" />
                </node>
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="2GAZfH" id="69s32WJ3f6d" role="398b2p">
        <node concept="TIC1d" id="69s32WJ3f69" role="2GAZfG">
          <node concept="398BVA" id="69s32WJ3fbw" role="TIC6M">
            <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
            <node concept="2Ry0Ak" id="2ZkYPo6ri55" role="iGT6I">
              <property role="2Ry0Am" value="ide" />
              <node concept="2Ry0Ak" id="2ZkYPo6ri5u" role="2Ry0An">
                <property role="2Ry0Am" value="jetbrains.mps.kotlin.idePlugin" />
                <node concept="2Ry0Ak" id="2ZkYPo6ri5z" role="2Ry0An">
                  <property role="2Ry0Am" value="source_gen" />
                </node>
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="nCB5N" id="69s32WJiEbE" role="nCB5Z">
        <ref role="nCB5Y" node="2eDSGe9d1oD" resolve="mps-workbench" />
      </node>
      <node concept="nCB5N" id="3JGpBe97Edy" role="nCB5Z">
        <ref role="nCB5Y" node="3dkXFAFkSFA" resolve="mps-persistence" />
      </node>
      <node concept="2sjeV3" id="13B1jmVzaEU" role="nCB5Z">
        <ref role="2sjeV2" node="2FD4j7hQCb6" resolve="kotlin-metadata" />
      </node>
      <node concept="2sjeV3" id="2wylC1jULzv" role="nCB5Z">
        <ref role="2sjeV2" node="2wylC1jULgB" resolve="kotlinx-metadata" />
      </node>
    </node>
    <node concept="2G$12M" id="Ye$g8PO8TD" role="3989C9">
      <property role="TrG5h" value="kotlin" />
      <node concept="1E1JtD" id="Ye$g8PO8Uc" role="2G$12L">
        <property role="BnDLt" value="true" />
        <property role="TrG5h" value="jetbrains.mps.kotlin" />
        <property role="3LESm3" value="6b3888c1-9802-44d8-8baf-f8e6c33ed689" />
        <property role="ZpmtF" value="true" />
        <node concept="398BVA" id="Ye$g8PO8Ud" role="3LF7KH">
          <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
          <node concept="2Ry0Ak" id="Ye$g8PO8Ue" role="iGT6I">
            <property role="2Ry0Am" value="languages" />
            <node concept="2Ry0Ak" id="Ye$g8PO8Uf" role="2Ry0An">
              <property role="2Ry0Am" value="kotlin" />
              <node concept="2Ry0Ak" id="Ye$g8PO8Ug" role="2Ry0An">
                <property role="2Ry0Am" value="jetbrains.mps.kotlin.mpl" />
              </node>
            </node>
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9hp" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9hq" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6LaO" resolve="jetbrains.mps.lang.structure" />
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9ht" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9hu" role="1SiIV1">
            <ref role="3bR37D" node="1H905DlDUSw" resolve="MPS.OpenAPI" />
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9hv" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9hw" role="1SiIV1">
            <ref role="3bR37D" node="mXGwHwhVPj" resolve="JDK" />
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9hx" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9hy" role="1SiIV1">
            <ref role="3bR37D" node="44LXwdzyvTi" resolve="Annotations" />
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9hz" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9h$" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6KXW" resolve="jetbrains.mps.lang.core" />
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9h_" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9hA" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6KYb" resolve="jetbrains.mps.baseLanguage" />
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9hD" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9hE" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6LfQ" resolve="jetbrains.mps.kernel" />
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9hF" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9hG" role="1SiIV1">
            <ref role="3bR37D" node="1TaHNgiIbIQ" resolve="MPS.Core" />
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9hH" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9hI" role="1SiIV1">
            <ref role="3bR37D" node="1d41uYMTVPB" resolve="jetbrains.mps.lang.scopes.runtime" />
          </node>
        </node>
        <node concept="1BupzO" id="Ye$g8PO9i1" role="3bR31x">
          <property role="3ZfqAx" value="models" />
          <property role="1Hdu6h" value="true" />
          <property role="1HemKv" value="true" />
          <node concept="3LXTmp" id="Ye$g8PO9i2" role="1HemKq">
            <node concept="398BVA" id="Ye$g8PO9hL" role="3LXTmr">
              <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
              <node concept="2Ry0Ak" id="Ye$g8PO9hM" role="iGT6I">
                <property role="2Ry0Am" value="languages" />
                <node concept="2Ry0Ak" id="Ye$g8PO9hN" role="2Ry0An">
                  <property role="2Ry0Am" value="kotlin" />
                  <node concept="2Ry0Ak" id="Ye$g8PO9hO" role="2Ry0An">
                    <property role="2Ry0Am" value="models" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3qWCbU" id="Ye$g8PO9i3" role="3LXTna">
              <property role="3qWCbO" value="**/*.mps, **/*.mpsr, **/.model" />
            </node>
          </node>
        </node>
        <node concept="1SiIV0" id="3cpjc8K$6PD" role="3bR37C">
          <node concept="3bR9La" id="3cpjc8K$6PE" role="1SiIV1">
            <ref role="3bR37D" node="1TaHNgiIbIZ" resolve="MPS.Editor" />
          </node>
        </node>
        <node concept="1E0d5M" id="7cyQleb98FA" role="1E1XAP">
          <ref role="1E0d5P" node="Ye$g8PO9xV" resolve="jetbrains.mps.kotlin.stdlib.jvm" />
        </node>
        <node concept="1SiIV0" id="463LxYcvAhW" role="3bR37C">
          <node concept="3bR9La" id="463LxYcvAhX" role="1SiIV1">
            <ref role="3bR37D" node="3MI1gu0QouH" resolve="jetbrains.mps.editor.runtime" />
          </node>
        </node>
        <node concept="1SiIV0" id="NA$kugApLh" role="3bR37C">
          <node concept="3bR9La" id="NA$kugApLi" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6LbO" resolve="jetbrains.mps.lang.traceable" />
          </node>
        </node>
        <node concept="1SiIV0" id="NA$kugApLj" role="3bR37C">
          <node concept="3bR9La" id="NA$kugApLk" role="1SiIV1">
            <ref role="3bR37D" node="sx8XDLCp97" resolve="jetbrains.mps.execution.util" />
          </node>
        </node>
        <node concept="1SiIV0" id="NA$kugApL_" role="3bR37C">
          <node concept="1Busua" id="NA$kugApLA" role="1SiIV1">
            <ref role="1Busuk" node="sx8XDLCp97" resolve="jetbrains.mps.execution.util" />
          </node>
        </node>
        <node concept="1SiIV0" id="5s7IH9yu2mf" role="3bR37C">
          <node concept="1Busua" id="5s7IH9yu2mg" role="1SiIV1">
            <ref role="1Busuk" node="7Kfy9QB6LbO" resolve="jetbrains.mps.lang.traceable" />
          </node>
        </node>
        <node concept="2EVzJI" id="463LxYcvAik" role="2EVzJD">
          <ref role="2EVzJJ" node="Ye$g8PO9xV" resolve="jetbrains.mps.kotlin.stdlib.jvm" />
        </node>
        <node concept="1SiIV0" id="5yEpxXMya1h" role="3bR37C">
          <node concept="3bR9La" id="5yEpxXMya1i" role="1SiIV1">
            <ref role="3bR37D" node="1TaHNgiIbJ$" resolve="jetbrains.mps.ide.editor" />
          </node>
        </node>
        <node concept="1SiIV0" id="2UZLF6pivEp" role="3bR37C">
          <node concept="3bR9La" id="2UZLF6pivEq" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6Lh7" resolve="jetbrains.mps.typesystemEngine" />
          </node>
        </node>
        <node concept="1SiIV0" id="$KlcZjOdbd" role="3bR37C">
          <node concept="1Busua" id="$KlcZjOdbe" role="1SiIV1">
            <ref role="1Busuk" node="3HV74$ebibC" resolve="jetbrains.mps.lang.text" />
          </node>
        </node>
        <node concept="3rtmxn" id="58ySuOXA$Ye" role="3bR31x">
          <node concept="3LXTmp" id="58ySuOXA$Yf" role="3rtmxm">
            <node concept="398BVA" id="58ySuOXA$Yg" role="3LXTmr">
              <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
              <node concept="2Ry0Ak" id="58ySuOXA$Yh" role="iGT6I">
                <property role="2Ry0Am" value="languages" />
                <node concept="2Ry0Ak" id="58ySuOXA$Yi" role="2Ry0An">
                  <property role="2Ry0Am" value="kotlin" />
                </node>
              </node>
            </node>
            <node concept="3qWCbU" id="58ySuOXA$Yk" role="3LXTna">
              <property role="3qWCbO" value="icons/**, resources/**" />
            </node>
          </node>
        </node>
        <node concept="1E0d5M" id="1ACpgrwmPoC" role="1E1XAP">
          <ref role="1E0d5P" node="1ACpgrwmP7U" resolve="jetbrains.mps.kotlin.stdlib" />
        </node>
        <node concept="2EVzJI" id="1ACpgrwmPoD" role="2EVzJD">
          <ref role="2EVzJJ" node="1ACpgrwmP7U" resolve="jetbrains.mps.kotlin.stdlib" />
        </node>
        <node concept="1SiIV0" id="39RySnS99AQ" role="3bR37C">
          <node concept="3bR9La" id="39RySnS99AR" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6LfK" resolve="jetbrains.mps.dataFlow.runtime" />
          </node>
        </node>
        <node concept="1SiIV0" id="39RySnS99AS" role="3bR37C">
          <node concept="3bR9La" id="39RySnS99AT" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6LeP" resolve="jetbrains.mps.analyzers.runtime" />
          </node>
        </node>
        <node concept="1SiIV0" id="3DLhCcqP5dh" role="3bR37C">
          <node concept="3bR9La" id="3DLhCcqP5di" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6Lg8" resolve="jetbrains.mps.runtime" />
          </node>
        </node>
        <node concept="1SiIV0" id="Tni1ZmaJn0" role="3bR37C">
          <node concept="3bR9La" id="Tni1ZmaJn1" role="1SiIV1">
            <ref role="3bR37D" node="3PMETvlnxVs" resolve="jetbrains.mps.kotlin.stubs" />
          </node>
        </node>
        <node concept="1yeLz9" id="Tni1ZmaJni" role="1TViLv">
          <property role="TrG5h" value="jetbrains.mps.kotlin.generator00" />
          <property role="3LESm3" value="d3337a44-d215-4189-8a03-b5053e6ae21d" />
          <node concept="1BupzO" id="Tni1ZmaJnA" role="3bR31x">
            <property role="3ZfqAx" value="generator/templates" />
            <property role="1Hdu6h" value="true" />
            <property role="1HemKv" value="true" />
            <node concept="3LXTmp" id="Tni1ZmaJnB" role="1HemKq">
              <node concept="398BVA" id="Tni1ZmaJnj" role="3LXTmr">
                <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
                <node concept="2Ry0Ak" id="Tni1ZmaJnk" role="iGT6I">
                  <property role="2Ry0Am" value="languages" />
                  <node concept="2Ry0Ak" id="Tni1ZmaJnl" role="2Ry0An">
                    <property role="2Ry0Am" value="kotlin" />
                    <node concept="2Ry0Ak" id="Tni1ZmaJnm" role="2Ry0An">
                      <property role="2Ry0Am" value="generator" />
                      <node concept="2Ry0Ak" id="Tni1ZmaJnn" role="2Ry0An">
                        <property role="2Ry0Am" value="templates" />
                      </node>
                    </node>
                  </node>
                </node>
              </node>
              <node concept="3qWCbU" id="Tni1ZmaJnC" role="3LXTna">
                <property role="3qWCbO" value="**/*.mps, **/*.mpsr, **/.model" />
              </node>
            </node>
          </node>
        </node>
        <node concept="2EVzJI" id="Rwku8tK4Ou" role="2EVzJD">
          <ref role="2EVzJJ" node="1ACpgrwmP7U" resolve="jetbrains.mps.kotlin.stdlib" />
        </node>
        <node concept="2EVzJI" id="Rwku8tK4Ov" role="2EVzJD">
          <ref role="2EVzJJ" node="1ACpgrwmP7U" resolve="jetbrains.mps.kotlin.stdlib" />
        </node>
        <node concept="2EVzJI" id="Rwku8tK4Ow" role="2EVzJD">
          <ref role="2EVzJJ" node="1ACpgrwmP7U" resolve="jetbrains.mps.kotlin.stdlib" />
        </node>
        <node concept="2EVzJI" id="Rwku8tK4Ox" role="2EVzJD">
          <ref role="2EVzJJ" node="1ACpgrwmP7U" resolve="jetbrains.mps.kotlin.stdlib" />
        </node>
        <node concept="2EVzJI" id="Rwku8tK4Oy" role="2EVzJD">
          <ref role="2EVzJJ" node="1ACpgrwmP7U" resolve="jetbrains.mps.kotlin.stdlib" />
        </node>
        <node concept="2EVzJI" id="Rwku8tK4Oz" role="2EVzJD">
          <ref role="2EVzJJ" node="1ACpgrwmP7U" resolve="jetbrains.mps.kotlin.stdlib" />
        </node>
        <node concept="2EVzJI" id="Rwku8tK4O$" role="2EVzJD">
          <ref role="2EVzJJ" node="1ACpgrwmP7U" resolve="jetbrains.mps.kotlin.stdlib" />
        </node>
      </node>
      <node concept="1E1JtD" id="Ye$g8PO8TM" role="2G$12L">
        <property role="BnDLt" value="true" />
        <property role="TrG5h" value="jetbrains.mps.kotlin.javaRefs" />
        <property role="3LESm3" value="9e4ff22b-60f1-43ef-a50b-f9f0fcec22e0" />
        <property role="ZpmtF" value="true" />
        <node concept="398BVA" id="Ye$g8PO8TS" role="3LF7KH">
          <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
          <node concept="2Ry0Ak" id="Ye$g8PO8U0" role="iGT6I">
            <property role="2Ry0Am" value="languages" />
            <node concept="2Ry0Ak" id="Ye$g8PO8U5" role="2Ry0An">
              <property role="2Ry0Am" value="kotlin.javaRefs" />
              <node concept="2Ry0Ak" id="Ye$g8PO8UO" role="2Ry0An">
                <property role="2Ry0Am" value="jetbrains.mps.kotlin.javaRefs.mpl" />
              </node>
            </node>
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9ir" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9is" role="1SiIV1">
            <ref role="3bR37D" node="1H905DlDUSw" resolve="MPS.OpenAPI" />
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9it" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9iu" role="1SiIV1">
            <ref role="3bR37D" node="mXGwHwhVPj" resolve="JDK" />
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9iv" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9iw" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6KYb" resolve="jetbrains.mps.baseLanguage" />
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9ix" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9iy" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6LfQ" resolve="jetbrains.mps.kernel" />
          </node>
        </node>
        <node concept="1BupzO" id="Ye$g8PO9iP" role="3bR31x">
          <property role="3ZfqAx" value="models" />
          <property role="1Hdu6h" value="true" />
          <property role="1HemKv" value="true" />
          <node concept="3LXTmp" id="Ye$g8PO9iQ" role="1HemKq">
            <node concept="398BVA" id="Ye$g8PO9i_" role="3LXTmr">
              <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
              <node concept="2Ry0Ak" id="Ye$g8PO9iA" role="iGT6I">
                <property role="2Ry0Am" value="languages" />
                <node concept="2Ry0Ak" id="Ye$g8PO9iB" role="2Ry0An">
                  <property role="2Ry0Am" value="kotlin.javaRefs" />
                  <node concept="2Ry0Ak" id="Ye$g8PO9iC" role="2Ry0An">
                    <property role="2Ry0Am" value="models" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3qWCbU" id="Ye$g8PO9iR" role="3LXTna">
              <property role="3qWCbO" value="**/*.mps, **/*.mpsr, **/.model" />
            </node>
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9IB" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9IC" role="1SiIV1">
            <ref role="3bR37D" node="Ye$g8PO8XA" resolve="jetbrains.mps.kotlin.baseLanguage.runtime" />
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9IV" role="3bR37C">
          <node concept="1Busua" id="Ye$g8PO9IW" role="1SiIV1">
            <ref role="1Busuk" node="Ye$g8PO8Uc" resolve="jetbrains.mps.kotlin" />
          </node>
        </node>
        <node concept="1SiIV0" id="2UZLF6pivEM" role="3bR37C">
          <node concept="3bR9La" id="2UZLF6pivEN" role="1SiIV1">
            <ref role="3bR37D" node="Ye$g8PO8Uc" resolve="jetbrains.mps.kotlin" />
          </node>
        </node>
      </node>
      <node concept="1E1JtD" id="Ye$g8PO8Uw" role="2G$12L">
        <property role="BnDLt" value="true" />
        <property role="TrG5h" value="jetbrains.mps.baseLanguage.kotlinRefs" />
        <property role="3LESm3" value="2405a196-e75d-462c-938b-ae8e3fac20aa" />
        <property role="ZpmtF" value="true" />
        <node concept="398BVA" id="Ye$g8PO8Ux" role="3LF7KH">
          <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
          <node concept="2Ry0Ak" id="Ye$g8PO8Uy" role="iGT6I">
            <property role="2Ry0Am" value="languages" />
            <node concept="2Ry0Ak" id="Ye$g8PO8Uz" role="2Ry0An">
              <property role="2Ry0Am" value="baseLanguage.kotlinRefs" />
              <node concept="2Ry0Ak" id="Ye$g8PO8UQ" role="2Ry0An">
                <property role="2Ry0Am" value="jetbrains.mps.baseLanguage.kotlinRefs.mpl" />
              </node>
            </node>
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9jf" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9jg" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6KYb" resolve="jetbrains.mps.baseLanguage" />
          </node>
        </node>
        <node concept="1BupzO" id="Ye$g8PO9jx" role="3bR31x">
          <property role="3ZfqAx" value="models" />
          <property role="1Hdu6h" value="true" />
          <property role="1HemKv" value="true" />
          <node concept="3LXTmp" id="Ye$g8PO9jy" role="1HemKq">
            <node concept="398BVA" id="Ye$g8PO9jh" role="3LXTmr">
              <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
              <node concept="2Ry0Ak" id="Ye$g8PO9ji" role="iGT6I">
                <property role="2Ry0Am" value="languages" />
                <node concept="2Ry0Ak" id="Ye$g8PO9jj" role="2Ry0An">
                  <property role="2Ry0Am" value="baseLanguage.kotlinRefs" />
                  <node concept="2Ry0Ak" id="Ye$g8PO9jk" role="2Ry0An">
                    <property role="2Ry0Am" value="models" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3qWCbU" id="Ye$g8PO9jz" role="3LXTna">
              <property role="3qWCbO" value="**/*.mps, **/*.mpsr, **/.model" />
            </node>
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9j$" role="3bR37C">
          <node concept="1Busua" id="Ye$g8PO9j_" role="1SiIV1">
            <ref role="1Busuk" node="7Kfy9QB6KYb" resolve="jetbrains.mps.baseLanguage" />
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9Jg" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9Jh" role="1SiIV1">
            <ref role="3bR37D" node="Ye$g8PO8Uc" resolve="jetbrains.mps.kotlin" />
          </node>
        </node>
        <node concept="1SiIV0" id="1t03Waz67Ar" role="3bR37C">
          <node concept="3bR9La" id="1t03Waz67As" role="1SiIV1">
            <ref role="3bR37D" node="Ye$g8PO8XA" resolve="jetbrains.mps.kotlin.baseLanguage.runtime" />
          </node>
        </node>
        <node concept="1SiIV0" id="4L0QGs1JVLT" role="3bR37C">
          <node concept="3bR9La" id="4L0QGs1JVLU" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6KXW" resolve="jetbrains.mps.lang.core" />
          </node>
        </node>
        <node concept="1SiIV0" id="4L0QGs1JVLV" role="3bR37C">
          <node concept="3bR9La" id="4L0QGs1JVLW" role="1SiIV1">
            <ref role="3bR37D" node="1d41uYMTRXo" resolve="jetbrains.mps.baseLanguage.scopes" />
          </node>
        </node>
        <node concept="1SiIV0" id="4L0QGs1JVLZ" role="3bR37C">
          <node concept="3bR9La" id="4L0QGs1JVM0" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6LfQ" resolve="jetbrains.mps.kernel" />
          </node>
        </node>
        <node concept="1SiIV0" id="4L0QGs1JVM1" role="3bR37C">
          <node concept="3bR9La" id="4L0QGs1JVM2" role="1SiIV1">
            <ref role="3bR37D" node="1TaHNgiIbIQ" resolve="MPS.Core" />
          </node>
        </node>
        <node concept="1SiIV0" id="7ffJaDGHIKG" role="3bR37C">
          <node concept="3bR9La" id="7ffJaDGHIKH" role="1SiIV1">
            <ref role="3bR37D" node="3PMETvlnxVs" resolve="jetbrains.mps.kotlin.stubs" />
          </node>
        </node>
        <node concept="1yeLz9" id="7ffJaDGHIKY" role="1TViLv">
          <property role="TrG5h" value="jetbrains.mps.baseLanguage.kotlinRefs.generator" />
          <property role="3LESm3" value="a3a83e36-5b27-4750-b637-9459331c4d9b" />
          <node concept="1SiIV0" id="7ffJaDGHIKZ" role="3bR37C">
            <node concept="3bR9La" id="7ffJaDGHIL0" role="1SiIV1">
              <ref role="3bR37D" node="Ye$g8PO8Uc" resolve="jetbrains.mps.kotlin" />
            </node>
          </node>
          <node concept="1BupzO" id="7ffJaDGHILk" role="3bR31x">
            <property role="3ZfqAx" value="generator/templates" />
            <property role="1Hdu6h" value="true" />
            <property role="1HemKv" value="true" />
            <node concept="3LXTmp" id="7ffJaDGHILl" role="1HemKq">
              <node concept="398BVA" id="7ffJaDGHIL1" role="3LXTmr">
                <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
                <node concept="2Ry0Ak" id="7ffJaDGHIL2" role="iGT6I">
                  <property role="2Ry0Am" value="languages" />
                  <node concept="2Ry0Ak" id="7ffJaDGHIL3" role="2Ry0An">
                    <property role="2Ry0Am" value="baseLanguage.kotlinRefs" />
                    <node concept="2Ry0Ak" id="7ffJaDGHIL4" role="2Ry0An">
                      <property role="2Ry0Am" value="generator" />
                      <node concept="2Ry0Ak" id="7ffJaDGHIL5" role="2Ry0An">
                        <property role="2Ry0Am" value="templates" />
                      </node>
                    </node>
                  </node>
                </node>
              </node>
              <node concept="3qWCbU" id="7ffJaDGHILm" role="3LXTna">
                <property role="3qWCbO" value="**/*.mps, **/*.mpsr, **/.model" />
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="1E1JtD" id="1G33vFCcOiL" role="2G$12L">
        <property role="BnDLt" value="true" />
        <property role="TrG5h" value="jetbrains.mps.kotlin.internal" />
        <property role="3LESm3" value="b17a9ec8-44a5-40a1-9216-058d277424eb" />
        <property role="ZpmtF" value="true" />
        <node concept="398BVA" id="1G33vFCcOrH" role="3LF7KH">
          <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
          <node concept="2Ry0Ak" id="1G33vFCcOtv" role="iGT6I">
            <property role="2Ry0Am" value="languages" />
            <node concept="2Ry0Ak" id="1G33vFCcOvg" role="2Ry0An">
              <property role="2Ry0Am" value="kotlin.internal" />
              <node concept="2Ry0Ak" id="1G33vFCcOxZ" role="2Ry0An">
                <property role="2Ry0Am" value="jetbrains.mps.kotlin.internal.mpl" />
              </node>
            </node>
          </node>
        </node>
        <node concept="1SiIV0" id="1G33vFCcO$6" role="3bR37C">
          <node concept="3bR9La" id="1G33vFCcO$7" role="1SiIV1">
            <ref role="3bR37D" node="Ye$g8PO8Uc" resolve="jetbrains.mps.kotlin" />
          </node>
        </node>
        <node concept="1BupzO" id="1G33vFCcO$o" role="3bR31x">
          <property role="3ZfqAx" value="models" />
          <property role="1Hdu6h" value="true" />
          <property role="1HemKv" value="true" />
          <node concept="3LXTmp" id="1G33vFCcO$p" role="1HemKq">
            <node concept="398BVA" id="1G33vFCcO$8" role="3LXTmr">
              <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
              <node concept="2Ry0Ak" id="1G33vFCcO$9" role="iGT6I">
                <property role="2Ry0Am" value="languages" />
                <node concept="2Ry0Ak" id="1G33vFCcO$a" role="2Ry0An">
                  <property role="2Ry0Am" value="kotlin.internal" />
                  <node concept="2Ry0Ak" id="1G33vFCcO$b" role="2Ry0An">
                    <property role="2Ry0Am" value="models" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3qWCbU" id="1G33vFCcO$q" role="3LXTna">
              <property role="3qWCbO" value="**/*.mps, **/*.mpsr, **/.model" />
            </node>
          </node>
        </node>
        <node concept="1yeLz9" id="1G33vFCcO$r" role="1TViLv">
          <property role="TrG5h" value="jetbrains.mps.kotlin.internal.generator" />
          <property role="3LESm3" value="1cc0e391-aafd-4f08-82fd-6126dbe80644" />
          <property role="ZpmtF" value="true" />
          <node concept="1SiIV0" id="1G33vFCcO$s" role="3bR37C">
            <node concept="3bR9La" id="1G33vFCcO$t" role="1SiIV1">
              <ref role="3bR37D" node="Ye$g8PO8Uc" resolve="jetbrains.mps.kotlin" />
            </node>
          </node>
          <node concept="1BupzO" id="1G33vFCcO$L" role="3bR31x">
            <property role="3ZfqAx" value="generator/templates" />
            <property role="1Hdu6h" value="true" />
            <property role="1HemKv" value="true" />
            <node concept="3LXTmp" id="1G33vFCcO$M" role="1HemKq">
              <node concept="398BVA" id="1G33vFCcO$u" role="3LXTmr">
                <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
                <node concept="2Ry0Ak" id="1G33vFCcO$v" role="iGT6I">
                  <property role="2Ry0Am" value="languages" />
                  <node concept="2Ry0Ak" id="1G33vFCcO$w" role="2Ry0An">
                    <property role="2Ry0Am" value="kotlin.internal" />
                    <node concept="2Ry0Ak" id="1G33vFCcO$x" role="2Ry0An">
                      <property role="2Ry0Am" value="generator" />
                      <node concept="2Ry0Ak" id="1G33vFCcO$y" role="2Ry0An">
                        <property role="2Ry0Am" value="templates" />
                      </node>
                    </node>
                  </node>
                </node>
              </node>
              <node concept="3qWCbU" id="1G33vFCcO$N" role="3LXTna">
                <property role="3qWCbO" value="**/*.mps, **/*.mpsr, **/.model" />
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="1E1JtD" id="1G33vFC9d3f" role="2G$12L">
        <property role="BnDLt" value="true" />
        <property role="TrG5h" value="jetbrains.mps.kotlin.smodel" />
        <property role="3LESm3" value="eb56ebf4-df56-438e-af06-fc1cd08b495a" />
        <property role="ZpmtF" value="true" />
        <node concept="398BVA" id="1G33vFC9d3g" role="3LF7KH">
          <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
          <node concept="2Ry0Ak" id="1G33vFC9d3h" role="iGT6I">
            <property role="2Ry0Am" value="languages" />
            <node concept="2Ry0Ak" id="1G33vFC9d3i" role="2Ry0An">
              <property role="2Ry0Am" value="kotlin.smodel" />
              <node concept="2Ry0Ak" id="1G33vFC9d3j" role="2Ry0An">
                <property role="2Ry0Am" value="jetbrains.mps.kotlin.smodel.mpl" />
              </node>
            </node>
          </node>
        </node>
        <node concept="1SiIV0" id="1G33vFC9dny" role="3bR37C">
          <node concept="3bR9La" id="1G33vFC9dnz" role="1SiIV1">
            <ref role="3bR37D" node="44LXwdzyvTi" resolve="Annotations" />
          </node>
        </node>
        <node concept="1SiIV0" id="1G33vFC9dn$" role="3bR37C">
          <node concept="3bR9La" id="1G33vFC9dn_" role="1SiIV1">
            <ref role="3bR37D" node="Ye$g8PO8Uc" resolve="jetbrains.mps.kotlin" />
          </node>
        </node>
        <node concept="1SiIV0" id="1G33vFC9dnA" role="3bR37C">
          <node concept="3bR9La" id="1G33vFC9dnB" role="1SiIV1">
            <ref role="3bR37D" node="Ye$g8PO8XA" resolve="jetbrains.mps.kotlin.baseLanguage.runtime" />
          </node>
        </node>
        <node concept="1SiIV0" id="1G33vFC9dnE" role="3bR37C">
          <node concept="3bR9La" id="1G33vFC9dnF" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6L9O" resolve="jetbrains.mps.lang.smodel" />
          </node>
        </node>
        <node concept="1SiIV0" id="1G33vFC9dnG" role="3bR37C">
          <node concept="3bR9La" id="1G33vFC9dnH" role="1SiIV1">
            <ref role="3bR37D" node="1TaHNgiIbIQ" resolve="MPS.Core" />
          </node>
        </node>
        <node concept="1SiIV0" id="1G33vFC9dnI" role="3bR37C">
          <node concept="3bR9La" id="1G33vFC9dnJ" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6LaO" resolve="jetbrains.mps.lang.structure" />
          </node>
        </node>
        <node concept="1SiIV0" id="1G33vFC9dnK" role="3bR37C">
          <node concept="3bR9La" id="1G33vFC9dnL" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6L4p" resolve="jetbrains.mps.lang.behavior" />
          </node>
        </node>
        <node concept="1BupzO" id="1G33vFC9do4" role="3bR31x">
          <property role="3ZfqAx" value="models" />
          <property role="1Hdu6h" value="true" />
          <property role="1HemKv" value="true" />
          <node concept="3LXTmp" id="1G33vFC9do5" role="1HemKq">
            <node concept="398BVA" id="1G33vFC9dnO" role="3LXTmr">
              <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
              <node concept="2Ry0Ak" id="1G33vFC9dnP" role="iGT6I">
                <property role="2Ry0Am" value="languages" />
                <node concept="2Ry0Ak" id="1G33vFC9dnQ" role="2Ry0An">
                  <property role="2Ry0Am" value="kotlin.smodel" />
                  <node concept="2Ry0Ak" id="1G33vFC9dnR" role="2Ry0An">
                    <property role="2Ry0Am" value="models" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3qWCbU" id="1G33vFC9do6" role="3LXTna">
              <property role="3qWCbO" value="**/*.mps, **/*.mpsr, **/.model" />
            </node>
          </node>
        </node>
        <node concept="1E0d5M" id="1G33vFC9do7" role="1E1XAP">
          <ref role="1E0d5P" node="7Kfy9QB6Lg8" resolve="jetbrains.mps.runtime" />
        </node>
        <node concept="1E0d5M" id="1G33vFC9do8" role="1E1XAP">
          <ref role="1E0d5P" node="1TaHNgiIbIQ" resolve="MPS.Core" />
        </node>
        <node concept="1E0d5M" id="1G33vFC9do9" role="1E1XAP">
          <ref role="1E0d5P" node="2Tl9xCDWpd" resolve="jetbrains.mps.lang.behavior.api" />
        </node>
        <node concept="1E0d5M" id="1G33vFC9doa" role="1E1XAP">
          <ref role="1E0d5P" node="bOvjGOUy$U" resolve="jetbrains.mps.lang.behavior.runtime" />
        </node>
        <node concept="1SiIV0" id="1G33vFC9dob" role="3bR37C">
          <node concept="1Busua" id="1G33vFC9doc" role="1SiIV1">
            <ref role="1Busuk" node="Ye$g8PO8Uc" resolve="jetbrains.mps.kotlin" />
          </node>
        </node>
        <node concept="1yeLz9" id="1G33vFC9dod" role="1TViLv">
          <property role="TrG5h" value="jetbrains.mps.kotlin.smodel.generator" />
          <property role="3LESm3" value="ed434957-2618-495b-849a-555505ee9617" />
          <property role="ZpmtF" value="true" />
          <node concept="1SiIV0" id="1G33vFC9doe" role="3bR37C">
            <node concept="3bR9La" id="1G33vFC9dof" role="1SiIV1">
              <ref role="3bR37D" node="7YI57w6K0hX" resolve="jetbrains.mps.lang.behavior#1225195312923" />
            </node>
          </node>
          <node concept="1SiIV0" id="1G33vFC9dog" role="3bR37C">
            <node concept="3bR9La" id="1G33vFC9doh" role="1SiIV1">
              <ref role="3bR37D" node="Ye$g8PO8TM" resolve="jetbrains.mps.kotlin.javaRefs" />
            </node>
          </node>
          <node concept="1SiIV0" id="1G33vFC9dok" role="3bR37C">
            <node concept="3bR9La" id="1G33vFC9dol" role="1SiIV1">
              <ref role="3bR37D" node="bOvjGOUy$U" resolve="jetbrains.mps.lang.behavior.runtime" />
            </node>
          </node>
          <node concept="1SiIV0" id="1G33vFC9dom" role="3bR37C">
            <node concept="3bR9La" id="1G33vFC9don" role="1SiIV1">
              <ref role="3bR37D" node="2Tl9xCDWpd" resolve="jetbrains.mps.lang.behavior.api" />
            </node>
          </node>
          <node concept="1SiIV0" id="1G33vFC9doq" role="3bR37C">
            <node concept="3bR9La" id="1G33vFC9dor" role="1SiIV1">
              <ref role="3bR37D" node="7Kfy9QB6Lg8" resolve="jetbrains.mps.runtime" />
            </node>
          </node>
          <node concept="1SiIV0" id="1G33vFC9dos" role="3bR37C">
            <node concept="3bR9La" id="1G33vFC9dot" role="1SiIV1">
              <ref role="3bR37D" node="7Kfy9QB6L4p" resolve="jetbrains.mps.lang.behavior" />
            </node>
          </node>
          <node concept="1BupzO" id="1G33vFC9doL" role="3bR31x">
            <property role="3ZfqAx" value="generator/templates" />
            <property role="1Hdu6h" value="true" />
            <property role="1HemKv" value="true" />
            <node concept="3LXTmp" id="1G33vFC9doM" role="1HemKq">
              <node concept="398BVA" id="1G33vFC9dou" role="3LXTmr">
                <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
                <node concept="2Ry0Ak" id="1G33vFC9dov" role="iGT6I">
                  <property role="2Ry0Am" value="languages" />
                  <node concept="2Ry0Ak" id="1G33vFC9dow" role="2Ry0An">
                    <property role="2Ry0Am" value="kotlin.smodel" />
                    <node concept="2Ry0Ak" id="1G33vFC9dox" role="2Ry0An">
                      <property role="2Ry0Am" value="generator" />
                      <node concept="2Ry0Ak" id="1G33vFC9doy" role="2Ry0An">
                        <property role="2Ry0Am" value="templates" />
                      </node>
                    </node>
                  </node>
                </node>
              </node>
              <node concept="3qWCbU" id="1G33vFC9doN" role="3LXTna">
                <property role="3qWCbO" value="**/*.mps, **/*.mpsr, **/.model" />
              </node>
            </node>
          </node>
        </node>
        <node concept="1SiIV0" id="1X$n7cxRqLs" role="3bR37C">
          <node concept="1Busua" id="1X$n7cxRqLt" role="1SiIV1">
            <ref role="1Busuk" node="Ye$g8PO8TM" resolve="jetbrains.mps.kotlin.javaRefs" />
          </node>
        </node>
        <node concept="1SiIV0" id="1ACpgrwmPpO" role="3bR37C">
          <node concept="3bR9La" id="1ACpgrwmPpP" role="1SiIV1">
            <ref role="3bR37D" node="1ACpgrwmP7U" resolve="jetbrains.mps.kotlin.stdlib" />
          </node>
        </node>
      </node>
      <node concept="1E1JtA" id="Tni1ZmaWkg" role="2G$12L">
        <property role="BnDLt" value="true" />
        <property role="TrG5h" value="jetbrains.mps.kotlin.idePlugin" />
        <property role="3LESm3" value="752ec1fc-1315-4539-b3f4-f4a0589c2d68" />
        <property role="3vZFNd" value="3kCd1ud3JDD/compile_ext" />
        <node concept="398BVA" id="Tni1ZmaWtb" role="3LF7KH">
          <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
          <node concept="2Ry0Ak" id="Tni1ZmaW_x" role="iGT6I">
            <property role="2Ry0Am" value="ide" />
            <node concept="2Ry0Ak" id="Tni1ZmaWAd" role="2Ry0An">
              <property role="2Ry0Am" value="jetbrains.mps.kotlin.idePlugin" />
              <node concept="2Ry0Ak" id="Tni1ZmaWAT" role="2Ry0An">
                <property role="2Ry0Am" value="jetbrains.mps.kotlin.idePlugin.msd" />
              </node>
            </node>
          </node>
        </node>
        <node concept="1SiIV0" id="Tni1ZmaWDX" role="3bR37C">
          <node concept="3bR9La" id="Tni1ZmaWDY" role="1SiIV1">
            <ref role="3bR37D" node="1H905DlDUSw" resolve="MPS.OpenAPI" />
          </node>
        </node>
        <node concept="1SiIV0" id="Tni1ZmaWDZ" role="3bR37C">
          <node concept="3bR9La" id="Tni1ZmaWE0" role="1SiIV1">
            <ref role="3bR37D" node="mXGwHwhVPj" resolve="JDK" />
          </node>
        </node>
        <node concept="1SiIV0" id="Tni1ZmaWE1" role="3bR37C">
          <node concept="3bR9La" id="Tni1ZmaWE2" role="1SiIV1">
            <ref role="3bR37D" node="1ia2VB5guYy" resolve="MPS.IDEA" />
          </node>
        </node>
        <node concept="1SiIV0" id="Tni1ZmaWE3" role="3bR37C">
          <node concept="3bR9La" id="Tni1ZmaWE4" role="1SiIV1">
            <ref role="3bR37D" node="Ye$g8PO8Uc" resolve="jetbrains.mps.kotlin" />
          </node>
        </node>
        <node concept="1SiIV0" id="Tni1ZmaWE5" role="3bR37C">
          <node concept="3bR9La" id="Tni1ZmaWE6" role="1SiIV1">
            <ref role="3bR37D" node="3PMETvlnxVs" resolve="jetbrains.mps.kotlin.stubs" />
          </node>
        </node>
        <node concept="1BupzO" id="Tni1ZmaWEr" role="3bR31x">
          <property role="3ZfqAx" value="models" />
          <property role="1Hdu6h" value="true" />
          <property role="1HemKv" value="true" />
          <node concept="3LXTmp" id="Tni1ZmaWEs" role="1HemKq">
            <node concept="398BVA" id="Tni1ZmaWEb" role="3LXTmr">
              <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
              <node concept="2Ry0Ak" id="Tni1ZmaWEc" role="iGT6I">
                <property role="2Ry0Am" value="ide" />
                <node concept="2Ry0Ak" id="Tni1ZmaWEd" role="2Ry0An">
                  <property role="2Ry0Am" value="jetbrains.mps.kotlin.idePlugin" />
                  <node concept="2Ry0Ak" id="Tni1ZmaWEe" role="2Ry0An">
                    <property role="2Ry0Am" value="models" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3qWCbU" id="Tni1ZmaWEt" role="3LXTna">
              <property role="3qWCbO" value="**/*.mps, **/*.mpsr, **/.model" />
            </node>
          </node>
        </node>
      </node>
      <node concept="1E1JtA" id="3PMETvlnxVs" role="2G$12L">
        <property role="BnDLt" value="true" />
        <property role="TrG5h" value="jetbrains.mps.kotlin.stubs" />
        <property role="3LESm3" value="6944825c-ddc2-4099-8cc7-5e6dbbf7f0be" />
        <property role="ZpmtF" value="true" />
        <property role="3vZFNd" value="3kCd1ud3JDD/compile_ext" />
        <node concept="398BVA" id="3PMETvlny0z" role="3LF7KH">
          <ref role="398BVh" node="1fy59xXoa5n" resolve="mps_home" />
          <node concept="2Ry0Ak" id="3PMETvlny1t" role="iGT6I">
            <property role="2Ry0Am" value="core" />
            <node concept="2Ry0Ak" id="3PMETvlny1W" role="2Ry0An">
              <property role="2Ry0Am" value="kotlin-stub" />
              <node concept="2Ry0Ak" id="3PMETvlny2P" role="2Ry0An">
                <property role="2Ry0Am" value="jetbrains.mps.kotlin.stubs.msd" />
              </node>
            </node>
          </node>
        </node>
        <node concept="1SiIV0" id="3PMETvlny5q" role="3bR37C">
          <node concept="3bR9La" id="3PMETvlny5r" role="1SiIV1">
            <ref role="3bR37D" node="1H905DlDUSw" resolve="MPS.OpenAPI" />
          </node>
        </node>
        <node concept="1SiIV0" id="3PMETvlny5s" role="3bR37C">
          <node concept="3bR9La" id="3PMETvlny5t" role="1SiIV1">
            <ref role="3bR37D" node="44LXwdzyvTi" resolve="Annotations" />
          </node>
        </node>
        <node concept="1SiIV0" id="3PMETvlny5u" role="3bR37C">
          <node concept="3bR9La" id="3PMETvlny5v" role="1SiIV1">
            <ref role="3bR37D" node="mXGwHwhVPj" resolve="JDK" />
          </node>
        </node>
        <node concept="1SiIV0" id="3PMETvlny5w" role="3bR37C">
          <node concept="3bR9La" id="3PMETvlny5x" role="1SiIV1">
            <ref role="3bR37D" node="1ia2VB5guYy" resolve="MPS.IDEA" />
          </node>
        </node>
        <node concept="1SiIV0" id="6qbFrjAuZsV" role="3bR37C">
          <node concept="3bR9La" id="6qbFrjAuZsW" role="1SiIV1">
            <ref role="3bR37D" node="uqqfP8JWSl" resolve="MPS.IDEA.Modules" />
          </node>
        </node>
        <node concept="1SiIV0" id="3PMETvlny5y" role="3bR37C">
          <node concept="3bR9La" id="3PMETvlny5z" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6KXW" resolve="jetbrains.mps.lang.core" />
          </node>
        </node>
        <node concept="1SiIV0" id="3PMETvlny5$" role="3bR37C">
          <node concept="3bR9La" id="3PMETvlny5_" role="1SiIV1">
            <ref role="3bR37D" node="Ye$g8PO8Uc" resolve="jetbrains.mps.kotlin" />
          </node>
        </node>
        <node concept="1SiIV0" id="3PMETvlny5A" role="3bR37C">
          <node concept="3bR9La" id="3PMETvlny5B" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6KYb" resolve="jetbrains.mps.baseLanguage" />
          </node>
        </node>
        <node concept="1SiIV0" id="3PMETvlny5C" role="3bR37C">
          <node concept="3bR9La" id="3PMETvlny5D" role="1SiIV1">
            <ref role="3bR37D" node="Ye$g8PO8TM" resolve="jetbrains.mps.kotlin.javaRefs" />
          </node>
        </node>
        <node concept="1SiIV0" id="3PMETvlny5E" role="3bR37C">
          <node concept="3bR9La" id="3PMETvlny5F" role="1SiIV1">
            <ref role="3bR37D" node="Ye$g8PO8Uw" resolve="jetbrains.mps.baseLanguage.kotlinRefs" />
          </node>
        </node>
        <node concept="1SiIV0" id="3PMETvlny5G" role="3bR37C">
          <node concept="3bR9La" id="3PMETvlny5H" role="1SiIV1">
            <ref role="3bR37D" node="1TaHNgiIbIQ" resolve="MPS.Core" />
          </node>
        </node>
        <node concept="1SiIV0" id="3PMETvlny5I" role="3bR37C">
          <node concept="3bR9La" id="3PMETvlny5J" role="1SiIV1">
            <ref role="3bR37D" node="1TaHNgiHrmy" resolve="jetbrains.mps.java.stub" />
          </node>
        </node>
        <node concept="1E1SXE" id="3PMETvloFjl" role="3bR37C">
          <property role="1E1SXH" value="true" />
          <ref role="1E1SXG" node="3dkXFAFkSFA" resolve="mps-persistence" />
          <node concept="398BVA" id="3PMETvloFjm" role="17Grwy">
            <ref role="398BVh" node="1fy59xXoa5n" resolve="mps_home" />
            <node concept="2Ry0Ak" id="Rwku8tKkCa" role="iGT6I">
              <property role="2Ry0Am" value="lib" />
              <node concept="2Ry0Ak" id="Rwku8tKkCk" role="2Ry0An">
                <property role="2Ry0Am" value="kotlin-metadata-jvm-2.3.0-mps.jar" />
              </node>
            </node>
          </node>
        </node>
        <node concept="1BupzO" id="3PMETvlny6h" role="3bR31x">
          <property role="3ZfqAx" value="models" />
          <property role="1Hdu6h" value="true" />
          <property role="1HemKv" value="true" />
          <node concept="3LXTmp" id="3PMETvlny6i" role="1HemKq">
            <node concept="398BVA" id="3PMETvlny69" role="3LXTmr">
              <ref role="398BVh" node="1fy59xXoa5n" resolve="mps_home" />
              <node concept="2Ry0Ak" id="3PMETvlny6a" role="iGT6I">
                <property role="2Ry0Am" value="core" />
                <node concept="2Ry0Ak" id="3PMETvlny6b" role="2Ry0An">
                  <property role="2Ry0Am" value="kotlin-stub" />
                  <node concept="2Ry0Ak" id="3PMETvlny6c" role="2Ry0An">
                    <property role="2Ry0Am" value="models" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3qWCbU" id="3PMETvlny6j" role="3LXTna">
              <property role="3qWCbO" value="**/*.mps, **/*.mpsr, **/.model" />
            </node>
          </node>
        </node>
        <node concept="1E1SXE" id="2wylC1jBIcx" role="3bR37C">
          <property role="1E1SXH" value="true" />
          <ref role="1E1SXG" node="3dkXFAFkSFA" resolve="mps-persistence" />
          <node concept="398BVA" id="2wylC1jBIcy" role="17Grwy">
            <ref role="398BVh" node="1fy59xXoa5n" resolve="mps_home" />
            <node concept="2Ry0Ak" id="Rwku8tKkHK" role="iGT6I">
              <property role="2Ry0Am" value="lib" />
              <node concept="2Ry0Ak" id="Rwku8tKkIL" role="2Ry0An">
                <property role="2Ry0Am" value="kotlinx-metadata-klib-2.3.0-mps.jar" />
              </node>
            </node>
          </node>
        </node>
      </node>
      <node concept="1E1JtA" id="1G33vFC9dMs" role="2G$12L">
        <property role="BnDLt" value="true" />
        <property role="TrG5h" value="jetbrains.mps.kotlin.smodel.runtime" />
        <property role="3LESm3" value="d23a40f1-3b52-44c2-822a-4d3bb398ef15" />
        <property role="ZpmtF" value="true" />
        <node concept="398BVA" id="1G33vFC9cRn" role="3LF7KH">
          <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
          <node concept="2Ry0Ak" id="1G33vFC9cT9" role="iGT6I">
            <property role="2Ry0Am" value="solutions" />
            <node concept="2Ry0Ak" id="1G33vFC9cWf" role="2Ry0An">
              <property role="2Ry0Am" value="kotlin.smodel.runtime" />
              <node concept="2Ry0Ak" id="1G33vFC9dlr" role="2Ry0An">
                <property role="2Ry0Am" value="jetbrains.mps.kotlin.smodel.runtime.msd" />
              </node>
            </node>
          </node>
        </node>
        <node concept="1SiIV0" id="1G33vFC9dTT" role="3bR37C">
          <node concept="3bR9La" id="1G33vFC9dTU" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6KXW" resolve="jetbrains.mps.lang.core" />
          </node>
        </node>
        <node concept="1SiIV0" id="1G33vFC9dTX" role="3bR37C">
          <node concept="3bR9La" id="1G33vFC9dTY" role="1SiIV1">
            <ref role="3bR37D" node="1TaHNgiIbIQ" resolve="MPS.Core" />
          </node>
        </node>
        <node concept="1BupzO" id="1G33vFC9dUf" role="3bR31x">
          <property role="3ZfqAx" value="models" />
          <property role="1Hdu6h" value="true" />
          <property role="1HemKv" value="true" />
          <node concept="3LXTmp" id="1G33vFC9dUg" role="1HemKq">
            <node concept="398BVA" id="1G33vFC9dTZ" role="3LXTmr">
              <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
              <node concept="2Ry0Ak" id="1G33vFC9dU0" role="iGT6I">
                <property role="2Ry0Am" value="solutions" />
                <node concept="2Ry0Ak" id="1G33vFC9dU1" role="2Ry0An">
                  <property role="2Ry0Am" value="kotlin.smodel.runtime" />
                  <node concept="2Ry0Ak" id="1G33vFC9dU2" role="2Ry0An">
                    <property role="2Ry0Am" value="models" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3qWCbU" id="1G33vFC9dUh" role="3LXTna">
              <property role="3qWCbO" value="**/*.mps, **/*.mpsr, **/.model" />
            </node>
          </node>
        </node>
      </node>
      <node concept="1E1JtA" id="Ye$g8PO8XA" role="2G$12L">
        <property role="BnDLt" value="true" />
        <property role="TrG5h" value="jetbrains.mps.kotlin.baseLanguage.runtime" />
        <property role="3LESm3" value="ee552a53-f5a7-42c7-b209-42227f41a990" />
        <property role="ZpmtF" value="true" />
        <node concept="398BVA" id="Ye$g8PO8XB" role="3LF7KH">
          <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
          <node concept="2Ry0Ak" id="Ye$g8PO8XC" role="iGT6I">
            <property role="2Ry0Am" value="solutions" />
            <node concept="2Ry0Ak" id="Ye$g8PO8XD" role="2Ry0An">
              <property role="2Ry0Am" value="kotlin.baseLanguage.runtime" />
              <node concept="2Ry0Ak" id="Ye$g8PO8XE" role="2Ry0An">
                <property role="2Ry0Am" value="jetbrains.mps.kotlin.baseLanguage.runtime.msd" />
              </node>
            </node>
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9jX" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9jY" role="1SiIV1">
            <ref role="3bR37D" node="1H905DlDUSw" resolve="MPS.OpenAPI" />
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9jZ" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9k0" role="1SiIV1">
            <ref role="3bR37D" node="mXGwHwhVPj" resolve="JDK" />
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9k1" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9k2" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6KYb" resolve="jetbrains.mps.baseLanguage" />
          </node>
        </node>
        <node concept="1BupzO" id="Ye$g8PO9kj" role="3bR31x">
          <property role="3ZfqAx" value="models" />
          <property role="1Hdu6h" value="true" />
          <property role="1HemKv" value="true" />
          <node concept="3LXTmp" id="Ye$g8PO9kk" role="1HemKq">
            <node concept="398BVA" id="Ye$g8PO9k3" role="3LXTmr">
              <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
              <node concept="2Ry0Ak" id="Ye$g8PO9k4" role="iGT6I">
                <property role="2Ry0Am" value="solutions" />
                <node concept="2Ry0Ak" id="Ye$g8PO9k5" role="2Ry0An">
                  <property role="2Ry0Am" value="kotlin.baseLanguage.runtime" />
                  <node concept="2Ry0Ak" id="Ye$g8PO9k6" role="2Ry0An">
                    <property role="2Ry0Am" value="models" />
                  </node>
                </node>
              </node>
            </node>
            <node concept="3qWCbU" id="Ye$g8PO9kl" role="3LXTna">
              <property role="3qWCbO" value="**/*.mps, **/*.mpsr, **/.model" />
            </node>
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9JP" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9JQ" role="1SiIV1">
            <ref role="3bR37D" node="Ye$g8PO8Uc" resolve="jetbrains.mps.kotlin" />
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9JR" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9JS" role="1SiIV1">
            <ref role="3bR37D" node="Ye$g8PO8Uw" resolve="jetbrains.mps.baseLanguage.kotlinRefs" />
          </node>
        </node>
        <node concept="1SiIV0" id="Ye$g8PO9JT" role="3bR37C">
          <node concept="3bR9La" id="Ye$g8PO9JU" role="1SiIV1">
            <ref role="3bR37D" node="Ye$g8PO8TM" resolve="jetbrains.mps.kotlin.javaRefs" />
          </node>
        </node>
        <node concept="1SiIV0" id="7cyQleb98FR" role="3bR37C">
          <node concept="3bR9La" id="7cyQleb98FS" role="1SiIV1">
            <ref role="3bR37D" node="7Kfy9QB6KXW" resolve="jetbrains.mps.lang.core" />
          </node>
        </node>
      </node>
      <node concept="3LEwk6" id="Ye$g8PO912" role="2G$12L">
        <property role="BnDLt" value="true" />
        <property role="TrG5h" value="jetbrains.mps.devkit.kotlin" />
        <property role="3LESm3" value="3605c367-b661-48bf-8131-d9bd75494e4d" />
        <node concept="398BVA" id="Ye$g8PO91H" role="3LF7KH">
          <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
          <node concept="2Ry0Ak" id="Ye$g8PO91N" role="iGT6I">
            <property role="2Ry0Am" value="devkits" />
            <node concept="2Ry0Ak" id="Ye$g8PO91S" role="2Ry0An">
              <property role="2Ry0Am" value="kotlin.devkit" />
              <node concept="2Ry0Ak" id="67woACzcUjm" role="2Ry0An">
                <property role="2Ry0Am" value="jetbrains.mps.devkit.kotlin.devkit" />
              </node>
            </node>
          </node>
        </node>
        <node concept="3LEDTy" id="Ye$g8PO9MG" role="3LEDUa">
          <ref role="3LEDTV" node="Ye$g8PO8Uc" resolve="jetbrains.mps.kotlin" />
        </node>
      </node>
      <node concept="3LEwk6" id="5I86xgmtLbe" role="2G$12L">
        <property role="BnDLt" value="true" />
        <property role="TrG5h" value="jetbrains.mps.devkit.kotlin.jvm" />
        <property role="3LESm3" value="4866b4b4-6ecd-49f3-ae68-c62248cc4306" />
        <node concept="398BVA" id="5I86xgmtLbf" role="3LF7KH">
          <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
          <node concept="2Ry0Ak" id="5I86xgmtLbg" role="iGT6I">
            <property role="2Ry0Am" value="devkits" />
            <node concept="2Ry0Ak" id="5I86xgmtLbh" role="2Ry0An">
              <property role="2Ry0Am" value="kotlin.devkit.jvm" />
              <node concept="2Ry0Ak" id="67woACzcUjZ" role="2Ry0An">
                <property role="2Ry0Am" value="jetbrains.mps.devkit.kotlin.jvm.devkit" />
              </node>
            </node>
          </node>
        </node>
        <node concept="3LEDTy" id="5I86xgmtLbl" role="3LEDUa">
          <ref role="3LEDTV" node="Ye$g8PO8TM" resolve="jetbrains.mps.kotlin.javaRefs" />
        </node>
        <node concept="3LEz8M" id="67woACzcUmJ" role="3LEz9a">
          <ref role="3LEz8N" node="7Kfy9QB6KXK" resolve="jetbrains.mps.devkit.general-purpose" />
        </node>
        <node concept="3LEDTy" id="67woACzcUmK" role="3LEDUa">
          <ref role="3LEDTV" node="Ye$g8PO8Uw" resolve="jetbrains.mps.baseLanguage.kotlinRefs" />
        </node>
        <node concept="3LEz8M" id="67woACzcUAG" role="3LEz9a">
          <ref role="3LEz8N" node="Ye$g8PO912" resolve="jetbrains.mps.devkit.kotlin" />
        </node>
        <node concept="3LEDTM" id="1ACpgrwmP_x" role="3LEDUa">
          <ref role="3LEDTN" node="Ye$g8PO9xV" resolve="jetbrains.mps.kotlin.stdlib.jvm" />
        </node>
      </node>
      <node concept="1E1JtA" id="1ACpgrwmP7U" role="2G$12L">
        <property role="BnDLt" value="true" />
        <property role="TrG5h" value="jetbrains.mps.kotlin.stdlib" />
        <property role="3LESm3" value="b50d89c0-0fb9-4105-b652-222148c26a9b" />
        <property role="ZpmtF" value="true" />
        <property role="3vZFNd" value="3kCd1ud3JDD/compile_ext" />
        <node concept="398BVA" id="1ACpgrwmP7V" role="3LF7KH">
          <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
          <node concept="2Ry0Ak" id="1ACpgrwmP7W" role="iGT6I">
            <property role="2Ry0Am" value="solutions" />
            <node concept="2Ry0Ak" id="1ACpgrwmP7X" role="2Ry0An">
              <property role="2Ry0Am" value="kotlin.stdlib" />
              <node concept="2Ry0Ak" id="1ACpgrwmP7Y" role="2Ry0An">
                <property role="2Ry0Am" value="jetbrains.mps.kotlin.stdlib.msd" />
              </node>
            </node>
          </node>
        </node>
        <node concept="1SiIV0" id="1ACpgrwmP86" role="3bR37C">
          <node concept="1BurEX" id="1ACpgrwmP87" role="1SiIV1">
            <node concept="398BVA" id="1ACpgrwmP88" role="1BurEY">
              <ref role="398BVh" node="1fy59xXoa5n" resolve="mps_home" />
              <node concept="2Ry0Ak" id="1ACpgrwmP89" role="iGT6I">
                <property role="2Ry0Am" value="plugins" />
                <node concept="2Ry0Ak" id="1ACpgrwmP8a" role="2Ry0An">
                  <property role="2Ry0Am" value="mps-kotlin" />
                  <node concept="2Ry0Ak" id="1ACpgrwmP8b" role="2Ry0An">
                    <property role="2Ry0Am" value="lib" />
                    <node concept="2Ry0Ak" id="1ACpgrwmP8c" role="2Ry0An">
                      <property role="2Ry0Am" value="kotlin-stdlib-2.3.0.jar" />
                    </node>
                  </node>
                </node>
              </node>
            </node>
          </node>
        </node>
        <node concept="1SiIV0" id="g24hXnlhTf" role="3bR37C">
          <node concept="3bR9La" id="g24hXnlhTg" role="1SiIV1">
            <property role="3bR36h" value="true" />
            <ref role="3bR37D" node="mXGwHwhVPj" resolve="JDK" />
          </node>
        </node>
      </node>
      <node concept="1E1JtA" id="Ye$g8PO9xV" role="2G$12L">
        <property role="BnDLt" value="true" />
        <property role="TrG5h" value="jetbrains.mps.kotlin.stdlib.jvm" />
        <property role="3LESm3" value="d2c5f31a-2aac-440d-a15c-2d8cba42bf3d" />
        <property role="ZpmtF" value="true" />
        <property role="3vZFNd" value="3kCd1ud3JDD/compile_ext" />
        <node concept="398BVA" id="Ye$g8PO9xW" role="3LF7KH">
          <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
          <node concept="2Ry0Ak" id="Ye$g8PO9xX" role="iGT6I">
            <property role="2Ry0Am" value="solutions" />
            <node concept="2Ry0Ak" id="Ye$g8PO9xZ" role="2Ry0An">
              <property role="2Ry0Am" value="kotlin.stdlib.jvm" />
              <node concept="2Ry0Ak" id="1ACpgrwmPnc" role="2Ry0An">
                <property role="2Ry0Am" value="jetbrains.mps.kotlin.stdlib.jvm.msd" />
              </node>
            </node>
          </node>
        </node>
        <node concept="1SiIV0" id="1ACpgrwmPrd" role="3bR37C">
          <node concept="3bR9La" id="1ACpgrwmPre" role="1SiIV1">
            <property role="3bR36h" value="true" />
            <ref role="3bR37D" node="mXGwHwhVPj" resolve="JDK" />
          </node>
        </node>
        <node concept="1SiIV0" id="1ACpgrwmPrf" role="3bR37C">
          <node concept="3bR9La" id="1ACpgrwmPrg" role="1SiIV1">
            <property role="3bR36h" value="true" />
            <ref role="3bR37D" node="1ACpgrwmP7U" resolve="jetbrains.mps.kotlin.stdlib" />
          </node>
        </node>
      </node>
      <node concept="1E1JtA" id="5MjKXSeu3D$" role="2G$12L">
        <property role="BnDLt" value="true" />
        <property role="TrG5h" value="jetbrains.mps.kotin.ui.dsl" />
        <property role="3LESm3" value="398d67d2-c2e9-11e2-ad49-6cf049e62ea4" />
        <property role="ZpmtF" value="true" />
        <property role="3vZFNd" value="3kCd1ud3JDD/compile_ext" />
        <node concept="398BVA" id="5MjKXSeu3Iw" role="3LF7KH">
          <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
          <node concept="2Ry0Ak" id="5MjKXSeu3Jq" role="iGT6I">
            <property role="2Ry0Am" value="solutions" />
            <node concept="2Ry0Ak" id="5MjKXSeu3JT" role="2Ry0An">
              <property role="2Ry0Am" value="kotlin.ui.dsl" />
              <node concept="2Ry0Ak" id="5MjKXSeu3KM" role="2Ry0An">
                <property role="2Ry0Am" value="jetbrains.mps.kotlin.ui.dsl.msd" />
              </node>
            </node>
          </node>
        </node>
        <node concept="1SiIV0" id="5MjKXSeu3Oh" role="3bR37C">
          <node concept="3bR9La" id="5MjKXSeu3Oi" role="1SiIV1">
            <property role="3bR36h" value="true" />
            <ref role="3bR37D" node="mXGwHwhVPj" resolve="JDK" />
          </node>
        </node>
        <node concept="1SiIV0" id="5MjKXSeu3Oj" role="3bR37C">
          <node concept="3bR9La" id="5MjKXSeu3Ok" role="1SiIV1">
            <property role="3bR36h" value="true" />
            <ref role="3bR37D" node="1ia2VB5guYy" resolve="MPS.IDEA" />
          </node>
        </node>
        <node concept="1SiIV0" id="1ACpgrwmPrh" role="3bR37C">
          <node concept="3bR9La" id="1ACpgrwmPri" role="1SiIV1">
            <property role="3bR36h" value="true" />
            <ref role="3bR37D" node="1ACpgrwmP7U" resolve="jetbrains.mps.kotlin.stdlib" />
          </node>
        </node>
      </node>
    </node>
    <node concept="398rNT" id="1fy59xXoa5m" role="1l3spd">
      <property role="TrG5h" value="idea_home" />
    </node>
    <node concept="398rNT" id="1fy59xXoa5n" role="1l3spd">
      <property role="TrG5h" value="mps_home" />
      <node concept="55IIr" id="1fy59xXoa5o" role="398pKh" />
    </node>
    <node concept="398rNT" id="1fy59xXoa5p" role="1l3spd">
      <property role="TrG5h" value="plugin_home" />
      <node concept="398BVA" id="1fy59xXoa5q" role="398pKh">
        <ref role="398BVh" node="1fy59xXoa5n" resolve="mps_home" />
        <node concept="2Ry0Ak" id="1fy59xXoa5r" role="iGT6I">
          <property role="2Ry0Am" value="plugins" />
          <node concept="2Ry0Ak" id="Ye$g8PO8TY" role="2Ry0An">
            <property role="2Ry0Am" value="mps-kotlin" />
          </node>
        </node>
      </node>
    </node>
    <node concept="55IIr" id="1fy59xXo9Yp" role="auvoZ">
      <node concept="2Ry0Ak" id="37Y2pBwGv2S" role="iGT6I">
        <property role="2Ry0Am" value="build" />
      </node>
    </node>
    <node concept="1l3spV" id="1fy59xXo9Yq" role="1l3spN">
      <node concept="28u9K_" id="1fdBXnioJRt" role="39821P">
        <property role="28hIV_" value="Manual packaging as stdlib is impossible to package otherwise" />
      </node>
      <node concept="m$_wl" id="Ye$g8PO953" role="39821P">
        <ref role="m_rDy" node="1diEraJ0skp" resolve="jetbrains.mps.kotlin" />
        <node concept="398223" id="3FtOY56ShQk" role="39821P">
          <node concept="3_J27D" id="3FtOY56ShQm" role="Nbhlr">
            <node concept="3Mxwew" id="3FtOY56ShRE" role="3MwsjC">
              <property role="3MwjfP" value="kotlinc" />
            </node>
          </node>
          <node concept="2HvfSZ" id="3FtOY56ShTD" role="39821P">
            <node concept="398BVA" id="3FtOY56ShY1" role="2HvfZ0">
              <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
              <node concept="2Ry0Ak" id="3FtOY56Si0v" role="iGT6I">
                <property role="2Ry0Am" value="kotlinc" />
              </node>
            </node>
          </node>
        </node>
        <node concept="398223" id="Ye$g8POamn" role="39821P">
          <node concept="28jJK3" id="2ZkYPo6ri9u" role="39821P">
            <node concept="398BVA" id="5_$mXMqPcg6" role="28jJRO">
              <ref role="398BVh" node="1fy59xXoa5p" resolve="plugin_home" />
              <node concept="2Ry0Ak" id="5_$mXMqPcgB" role="iGT6I">
                <property role="2Ry0Am" value="lib" />
                <node concept="2Ry0Ak" id="5_$mXMqPcgG" role="2Ry0An">
                  <property role="2Ry0Am" value="kotlin-builtins.jar" />
                </node>
              </node>
            </node>
          </node>
          <node concept="28jJK3" id="4u1Fin18OSy" role="39821P">
            <node concept="398BVA" id="4xYibpMP5$" role="28jJRO">
              <ref role="398BVh" node="1fy59xXoa5n" resolve="mps_home" />
              <node concept="2Ry0Ak" id="4xYibpMP5_" role="iGT6I">
                <property role="2Ry0Am" value="plugins" />
                <node concept="2Ry0Ak" id="4xYibpMP5A" role="2Ry0An">
                  <property role="2Ry0Am" value="mps-kotlin" />
                  <node concept="2Ry0Ak" id="4xYibpMP5B" role="2Ry0An">
                    <property role="2Ry0Am" value="lib" />
                    <node concept="2Ry0Ak" id="4xYibpMP5C" role="2Ry0An">
                      <property role="2Ry0Am" value="kotlin-stdlib-2.3.0.jar" />
                    </node>
                  </node>
                </node>
              </node>
            </node>
          </node>
          <node concept="28jJK3" id="2I9TXtJz75K" role="39821P">
            <node concept="398BVA" id="4xYibpMP5U" role="28jJRO">
              <ref role="398BVh" node="1fy59xXoa5n" resolve="mps_home" />
              <node concept="2Ry0Ak" id="4xYibpMP5V" role="iGT6I">
                <property role="2Ry0Am" value="plugins" />
                <node concept="2Ry0Ak" id="4xYibpMP5W" role="2Ry0An">
                  <property role="2Ry0Am" value="mps-kotlin" />
                  <node concept="2Ry0Ak" id="4xYibpMP5X" role="2Ry0An">
                    <property role="2Ry0Am" value="lib" />
                    <node concept="2Ry0Ak" id="2HZlT7eFxG9" role="2Ry0An">
                      <property role="2Ry0Am" value="kotlin-stdlib-2.3.0-all.jar" />
                    </node>
                  </node>
                </node>
              </node>
            </node>
          </node>
          <node concept="3981dx" id="2ZkYPo6W$m_" role="39821P">
            <node concept="3_J27D" id="2ZkYPo6W$mB" role="Nbhlr">
              <node concept="3Mxwew" id="2ZkYPo6W$n9" role="3MwsjC">
                <property role="3MwjfP" value="kotlin-ide.jar" />
              </node>
            </node>
            <node concept="Saw0i" id="2ZkYPo6W$nb" role="39821P">
              <ref role="Saw0g" node="69s32WJ3enL" resolve="kotlinIde" />
            </node>
          </node>
          <node concept="3_J27D" id="Ye$g8POamp" role="Nbhlr">
            <node concept="3Mxwew" id="Ye$g8POaoq" role="3MwsjC">
              <property role="3MwjfP" value="lib" />
            </node>
          </node>
        </node>
        <node concept="pUk6x" id="4u1Fin18OB9" role="pUk7w" />
      </node>
    </node>
    <node concept="10PD9b" id="1fy59xXoa3h" role="10PD9s" />
    <node concept="3b7kt6" id="1fy59xXoa3m" role="10PD9s" />
    <node concept="13uUGR" id="1fy59xXoa$O" role="1l3spa">
      <ref role="13uUGO" node="6eCuTcwOnJO" resolve="IDEA" />
      <node concept="398BVA" id="1fy59xXoa$P" role="13uUGP">
        <ref role="398BVh" node="1fy59xXoa5m" resolve="idea_home" />
      </node>
    </node>
    <node concept="2sgV4H" id="1fy59xXoa$S" role="1l3spa">
      <ref role="1l3spb" node="6WtY9M1bDN0" resolve="mpsJava" />
    </node>
    <node concept="2sgV4H" id="4LpBsa24fU4" role="1l3spa">
      <ref role="1l3spb" node="6S1jmf0xDFC" resolve="mpsBootstrapCore" />
    </node>
    <node concept="2sgV4H" id="69s32WJiEog" role="1l3spa">
      <ref role="1l3spb" node="2eDSGe9d1ot" resolve="mpsWorkbench" />
    </node>
    <node concept="2sgV4H" id="2I9TXtJuZY2" role="1l3spa">
      <ref role="1l3spb" node="5rNMDvYzelV" resolve="mpsMakePlugin" />
    </node>
    <node concept="2sgV4H" id="638A2dYmtlA" role="1l3spa">
      <ref role="1l3spb" node="5D1dJ7xWer5" resolve="mpsCore" />
    </node>
    <node concept="398rNT" id="3PMETvlHX2y" role="1l3spd">
      <property role="TrG5h" value="kotlinc_home" />
      <node concept="398BVA" id="3PMETvlHX2z" role="398pKh">
        <ref role="398BVh" node="1fy59xXoa5n" resolve="mps_home" />
        <node concept="2Ry0Ak" id="3PMETvlHX2$" role="iGT6I">
          <property role="2Ry0Am" value="plugins" />
          <node concept="2Ry0Ak" id="3PMETvlHX2_" role="2Ry0An">
            <property role="2Ry0Am" value="mps-kotlin" />
            <node concept="2Ry0Ak" id="3PMETvlHX2A" role="2Ry0An">
              <property role="2Ry0Am" value="kotlinc" />
            </node>
          </node>
        </node>
      </node>
    </node>
  </node>
  </model>