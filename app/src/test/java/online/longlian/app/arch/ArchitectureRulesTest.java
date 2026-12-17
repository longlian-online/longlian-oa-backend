package online.longlian.app.arch;

import com.baomidou.mybatisplus.extension.service.IService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.app.common.annotation.RequireAdminRole;
import online.longlian.app.common.annotation.RequireOrgOwner;
import online.longlian.app.common.annotation.RequireOrgPermission;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.result.Result;
import online.longlian.app.usecase.mytask.ClaimedTaskLoadService;
import online.longlian.app.usecase.notification.AdminReviewNotificationPublisher;
import online.longlian.app.usecase.notification.InboxNotificationService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * 架构守门测试：固化 usecase / service / infra 三层单向依赖、禁止 ServiceImpl/IService 以及 Controller 响应包装规范。
 */
class ArchitectureRulesTest {

    private static JavaClasses productionClasses;

    @BeforeAll
    static void loadProductionClasses() {
        productionClasses = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("online.longlian.app");
    }

    @Test
    void infraLayerShouldNotDependOnBusinessOrControllerLayers() {
        noClasses()
                .that().resideInAPackage("..app.infra..")
                .should().dependOnClassesThat()
                .resideInAnyPackage("..app.service..", "..app.usecase..", "..app.controller..")
                .check(productionClasses);
    }

    @Test
    void serviceLayerShouldNotDependOnUsecaseOrControllerLayers() {
        // 存量 3 个跨模块通知/负载查询依赖待后续事件解耦后收口；禁止新增任何 service → usecase 或 controller 依赖。
        noClasses()
                .that().resideInAPackage("..app.service..")
                .should().dependOnClassesThat(
                        resideInAnyPackage("..app.usecase..", "..app.controller..")
                                .and(com.tngtech.archunit.base.DescribedPredicate.not(
                                        assignableTo(ClaimedTaskLoadService.class)
                                                .or(assignableTo(InboxNotificationService.class))
                                                .or(assignableTo(AdminReviewNotificationPublisher.class)))))
                .check(productionClasses);
    }

    @Test
    void usecaseLayerShouldNotDependOnControllerLayer() {
        noClasses()
                .that().resideInAPackage("..app.usecase..")
                .should().dependOnClassesThat()
                .resideInAPackage("..app.controller..")
                .check(productionClasses);
    }

    @Test
    void businessLayersShouldNotUseMyBatisPlusServiceImplOrIService() {
        noClasses()
                .that().resideInAnyPackage("..app.usecase..", "..app.service..", "..app.infra..")
                .should().beAssignableTo(ServiceImpl.class)
                .orShould().beAssignableTo(IService.class)
                .check(productionClasses);
    }

    @Test
    void controllerEndpointsShouldNotReturnResultDirectly() {
        methods()
                .that().areDeclaredInClassesThat().resideInAPackage("..app.controller..")
                .and().areAnnotatedWith(RequestMapping.class)
                .or().areAnnotatedWith(GetMapping.class)
                .or().areAnnotatedWith(PostMapping.class)
                .or().areAnnotatedWith(PutMapping.class)
                .or().areAnnotatedWith(DeleteMapping.class)
                .or().areAnnotatedWith(PatchMapping.class)
                .should().notHaveRawReturnType(Result.class)
                .check(productionClasses);
    }

    @Test
    void syncEventListenersShouldNotDependOnExternalIoClients() {
        noClasses()
                .that(haveSynchronousEventListener())
                .should().dependOnClassesThat()
                .resideInAnyPackage(
                        "..app.infra.webhook..",
                        "..app.infra.mail..",
                        "..app.infra.storage..",
                        "java.net.http..",
                        "org.springframework.web.client..",
                        "okhttp3..")
                .because("同步 @EventListener 在发布方事务内同线程执行，严禁直接发起外部网络或远程 IO；请改写 Outbox 或使用 @TransactionalEventListener(AFTER_COMMIT) + @Async")
                .check(productionClasses);
    }

    @Test
    void orgAdminEndpointsShouldDeclareOrgRbacAnnotationAndNotPreAuthorize() {
        java.util.List<String> violations = new java.util.ArrayList<>();
        for (JavaClass javaClass : productionClasses) {
            if (!javaClass.getPackageName().startsWith("online.longlian.app.controller.orgadmin")) {
                continue;
            }
            boolean classOwner = javaClass.isAnnotatedWith(RequireOrgOwner.class);
            boolean classPerm = javaClass.isAnnotatedWith(RequireOrgPermission.class);
            if (javaClass.isAnnotatedWith(PreAuthorize.class)) {
                violations.add(javaClass.getSimpleName() + " 禁止使用 @PreAuthorize");
            }
            if (classOwner && classPerm) {
                violations.add(javaClass.getSimpleName() + " 不能同时标注 @RequireOrgOwner 与 @RequireOrgPermission");
            }
            for (JavaMethod method : javaClass.getMethods()) {
                boolean isEndpoint = method.isAnnotatedWith(RequestMapping.class)
                        || method.isAnnotatedWith(GetMapping.class)
                        || method.isAnnotatedWith(PostMapping.class)
                        || method.isAnnotatedWith(PutMapping.class)
                        || method.isAnnotatedWith(DeleteMapping.class)
                        || method.isAnnotatedWith(PatchMapping.class);
                if (!isEndpoint) {
                    continue;
                }
                if (method.isAnnotatedWith(PreAuthorize.class)) {
                    violations.add(javaClass.getSimpleName() + "#" + method.getName() + " 禁止使用 @PreAuthorize");
                }
                boolean methodOwner = method.isAnnotatedWith(RequireOrgOwner.class);
                boolean methodPerm = method.isAnnotatedWith(RequireOrgPermission.class);
                if (methodOwner && methodPerm) {
                    violations.add(javaClass.getSimpleName() + "#" + method.getName() + " 不能同时标注 @RequireOrgOwner 与 @RequireOrgPermission");
                }
                if (!methodOwner && !methodPerm && !classOwner && !classPerm) {
                    violations.add(javaClass.getSimpleName() + "#" + method.getName() + " 缺少 @RequireOrgPermission 或 @RequireOrgOwner");
                }
            }
        }
        org.assertj.core.api.Assertions.assertThat(violations).isEmpty();
    }

    @Test
    void adminEndpointsShouldDeclareRequireAdminRoleAndNotPreAuthorize() {
        java.util.List<String> violations = new java.util.ArrayList<>();
        for (JavaClass javaClass : productionClasses) {
            if (!javaClass.getPackageName().startsWith("online.longlian.app.controller.admin")) {
                continue;
            }
            if (javaClass.isAnnotatedWith(PreAuthorize.class)) {
                violations.add(javaClass.getSimpleName() + " 禁止使用 @PreAuthorize");
            }
            boolean classAdminRole = javaClass.isAnnotatedWith(RequireAdminRole.class);
            for (JavaMethod method : javaClass.getMethods()) {
                boolean isEndpoint = method.isAnnotatedWith(RequestMapping.class)
                        || method.isAnnotatedWith(GetMapping.class)
                        || method.isAnnotatedWith(PostMapping.class)
                        || method.isAnnotatedWith(PutMapping.class)
                        || method.isAnnotatedWith(DeleteMapping.class)
                        || method.isAnnotatedWith(PatchMapping.class);
                if (!isEndpoint) {
                    continue;
                }
                if (method.isAnnotatedWith(PreAuthorize.class)) {
                    violations.add(javaClass.getSimpleName() + "#" + method.getName() + " 禁止使用 @PreAuthorize");
                }
                if (!classAdminRole && !method.isAnnotatedWith(RequireAdminRole.class)) {
                    violations.add(javaClass.getSimpleName() + "#" + method.getName() + " 缺少 @RequireAdminRole");
                }
            }
        }
        org.assertj.core.api.Assertions.assertThat(violations).isEmpty();
    }

    @Test
    void openEndpointsShouldNotDeclareUserSessionOrOrgRbacAnnotations() {
        java.util.List<String> violations = new java.util.ArrayList<>();
        for (JavaClass javaClass : productionClasses) {
            if (!javaClass.getPackageName().startsWith("online.longlian.app.controller.open")) {
                continue;
            }
            if (javaClass.isAnnotatedWith(RequireOrgOwner.class)
                    || javaClass.isAnnotatedWith(RequireOrgPermission.class)
                    || javaClass.isAnnotatedWith(RequireAdminRole.class)) {
                violations.add(javaClass.getSimpleName() + " 不允许声明组织管理或平台管理鉴权注解");
            }
            for (JavaMethod method : javaClass.getMethods()) {
                if (method.isAnnotatedWith(RequireOrgOwner.class)
                        || method.isAnnotatedWith(RequireOrgPermission.class)
                        || method.isAnnotatedWith(RequireAdminRole.class)) {
                    violations.add(javaClass.getSimpleName() + "#" + method.getName() + " 不允许声明组织管理或平台管理鉴权注解");
                }
                for (var param : method.getParameters()) {
                    if (param.isAnnotatedWith(UserSession.class)) {
                        violations.add(javaClass.getSimpleName() + "#" + method.getName() + " 不允许使用 @UserSession");
                    }
                }
            }
        }
        org.assertj.core.api.Assertions.assertThat(violations).isEmpty();
    }

    @Test
    void voIdFieldsShouldSerializeAsString() {
        java.util.List<String> violations = new java.util.ArrayList<>();
        for (JavaClass javaClass : productionClasses) {
            if (!javaClass.getPackageName().startsWith("online.longlian.app.pojo.vo")) {
                continue;
            }
            if (javaClass.getSimpleName().endsWith("Builder")) {
                continue;
            }
            for (var field : javaClass.getFields()) {
                if (field.getModifiers().contains(com.tngtech.archunit.core.domain.JavaModifier.STATIC)) {
                    continue;
                }
                String name = field.getName();
                if (!"id".equals(name) && !name.endsWith("Id") && !name.endsWith("Ids")) {
                    continue;
                }
                String rawType = field.getRawType().getName();
                if ("java.lang.String".equals(rawType)) {
                    continue;
                }
                if (field.isAnnotatedWith(JsonLongIdString.class)) {
                    continue;
                }
                // Collection<String> 也允许直接作为字符串数组返回
                if (java.util.Collection.class.isAssignableFrom(field.getRawType().reflect())
                        && field.getType().getName().contains("java.lang.String")) {
                    continue;
                }
                violations.add(javaClass.getSimpleName() + "." + name + " (" + rawType
                        + ") 必须使用 String 或标注 @JsonLongIdString 以字符串形式返回");
            }
        }
        org.assertj.core.api.Assertions.assertThat(violations).isEmpty();
    }

    /**
     * Lombok 为单小写字母前缀驼峰字段（如 eTag、xAxis）生成 getETag()/setETag()，
     * Jackson 默认会推导为全小写前缀（etag）导致前后端字段失配，必须显式标注 @JsonProperty。
     */
    @Test
    void singleLetterCamelCaseDtoAndVoFieldsShouldDeclareJsonProperty() {
        java.util.List<String> violations = new java.util.ArrayList<>();
        for (JavaClass javaClass : productionClasses) {
            String pkg = javaClass.getPackageName();
            if (!pkg.startsWith("online.longlian.app.pojo.dto") && !pkg.startsWith("online.longlian.app.pojo.vo")) {
                continue;
            }
            if (javaClass.getSimpleName().endsWith("Builder") || javaClass.isRecord()) {
                continue;
            }
            for (var field : javaClass.getFields()) {
                if (field.getModifiers().contains(com.tngtech.archunit.core.domain.JavaModifier.STATIC)) {
                    continue;
                }
                String name = field.getName();
                if (name.length() < 2
                        || !Character.isLowerCase(name.charAt(0))
                        || !Character.isUpperCase(name.charAt(1))) {
                    continue;
                }
                if (field.isAnnotatedWith(JsonProperty.class) || field.isAnnotatedWith(JsonIgnore.class)) {
                    continue;
                }
                violations.add(javaClass.getSimpleName() + "." + name
                        + " 为单字母前缀驼峰字段，必须显式标注 @JsonProperty(\"" + name + "\") 以免 Lombok/Jackson 属性名退化");
            }
        }
        org.assertj.core.api.Assertions.assertThat(violations).isEmpty();
    }

    private static DescribedPredicate<JavaClass> haveSynchronousEventListener() {
        return new DescribedPredicate<>("have a synchronous @EventListener method (without @Async)") {
            @Override
            public boolean test(JavaClass javaClass) {
                if (javaClass.isAnnotatedWith(Async.class)) {
                    return false;
                }
                for (JavaMethod method : javaClass.getMethods()) {
                    if (method.isAnnotatedWith(EventListener.class) && !method.isAnnotatedWith(Async.class)) {
                        return true;
                    }
                }
                return false;
            }
        };
    }
}
