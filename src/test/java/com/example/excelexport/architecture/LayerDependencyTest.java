package com.example.excelexport.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

public class LayerDependencyTest {

    private final JavaClasses classes = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.example.excelexport");

    @Test
    public void fourLayersPointInward() {
        ArchRule rule = layeredArchitecture()
                .consideringAllDependencies()
                .layer("Interfaces").definedBy("com.example.excelexport.interfaces..")
                .layer("Application").definedBy("com.example.excelexport.application..")
                .layer("Domain").definedBy("com.example.excelexport.domain..")
                .layer("Infrastructure").definedBy("com.example.excelexport.infrastructure..")
                .whereLayer("Interfaces").mayNotBeAccessedByAnyLayer()
                .whereLayer("Application").mayOnlyBeAccessedByLayers("Interfaces")
                .whereLayer("Domain").mayOnlyBeAccessedByLayers("Interfaces", "Application", "Infrastructure")
                .whereLayer("Infrastructure").mayNotBeAccessedByAnyLayer();
        rule.check(classes);
    }

    @Test
    public void domainDoesNotDependOnFrameworksOrOtherLayers() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("com.example.excelexport.domain..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "org.springframework..",
                        "com.baomidou..",
                        "org.apache.ibatis..",
                        "com.alibaba.excel",
                        "com.alibaba.excel.write..",
                        "com.alibaba.excel.read..",
                        "com.alibaba.excel.support..",
                        "com.example.excelexport.application..",
                        "com.example.excelexport.interfaces..",
                        "com.example.excelexport.infrastructure..");
        rule.check(classes);
    }

    @Test
    public void callersDoNotTouchTheThreadPoolOrInfrastructure() {
        ArchRule noPool = noClasses()
                .that().resideInAnyPackage(
                        "com.example.excelexport.interfaces..",
                        "com.example.excelexport.application..",
                        "com.example.excelexport.domain..")
                .should().dependOnClassesThat().haveFullyQualifiedName(
                        "org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor");
        noPool.check(classes);

        ArchRule noInfrastructure = noClasses()
                .that().resideInAnyPackage(
                        "com.example.excelexport.interfaces..",
                        "com.example.excelexport.application..",
                        "com.example.excelexport.domain..")
                .should().dependOnClassesThat().resideInAPackage("com.example.excelexport.infrastructure..");
        noInfrastructure.check(classes);
    }
}
