package com.yourname.donation;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import java.util.List;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/** Giữ ranh giới modular monolith (spec §6.3): module chỉ gọi nhau qua gói gốc (XxxApi, sự kiện), không chạm nội bộ. */
@AnalyzeClasses(packages = "com.yourname.donation", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final String BASE = "com.yourname.donation.";
    /** Cập nhật danh sách này khi thêm module mới. */
    private static final List<String> MODULES = List.of("identity", "organizer", "campaign", "storage", "notification", "donation", "expense", "volunteer", "interaction", "admin", "report");
    private static final List<String> INTERNAL_LAYERS = List.of("api", "application", "domain", "infrastructure");

    @ArchTest
    static final ArchRule controllersDoNotTouchRepositoriesDirectly =
            noClasses().that().haveSimpleNameEndingWith("Controller")
                    .should().dependOnClassesThat().haveSimpleNameEndingWith("Repository");

    @ArchTest
    static final ArchRule domainDoesNotDependOnApiApplicationOrInfrastructure =
            noClasses().that().resideInAPackage("..domain..")
                    .should().dependOnClassesThat().resideInAnyPackage("..api..", "..application..", "..infrastructure..");

    @ArchTest
    static final ArchRule modulesAreFreeOfCycles =
            slices().matching(BASE + "(*)..").should().beFreeOfCycles();

    @ArchTest
    static final ArchRule entitiesStayInsideTheirDomainPackage =
            classes().that().areAnnotatedWith(jakarta.persistence.Entity.class)
                    .should().resideInAPackage("..domain..");

    /** Mỗi module không được import gói nội bộ (api/application/domain/infrastructure) của module khác. */
    @ArchTest
    static void noModuleReachesIntoAnotherModulesInternals(JavaClasses classes) {
        for (String module : MODULES) {
            String[] foreignInternals = MODULES.stream().filter(other -> !other.equals(module))
                    .flatMap(other -> INTERNAL_LAYERS.stream().map(layer -> BASE + other + "." + layer + ".."))
                    .toArray(String[]::new);
            noClasses().that().resideInAPackage(BASE + module + "..")
                    .should().dependOnClassesThat().resideInAnyPackage(foreignInternals)
                    .as("Module '" + module + "' không được dùng gói nội bộ của module khác")
                    .check(classes);
        }
    }
}
