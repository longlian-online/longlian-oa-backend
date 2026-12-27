package online.longlian.app.arch;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.params.ParameterizedTest;
import org.mockito.Mock;
import org.mockito.Spy;
import org.springframework.asm.AnnotationVisitor;
import org.springframework.asm.ClassReader;
import org.springframework.asm.ClassVisitor;
import org.springframework.asm.ClassWriter;
import org.springframework.asm.FieldVisitor;
import org.springframework.asm.Handle;
import org.springframework.asm.MethodVisitor;
import org.springframework.asm.Opcodes;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * 测试卫生与反刷覆盖率字节码守门测试：
 * <ol>
 *     <li>禁止新建 {@code *Coverage*} 拼盘式刷覆盖率测试类；</li>
 *     <li>禁止在测试目录提交 {@code @Disabled} 手工调试脚本或僵尸测试（含 {@code @Nested} 内部类）；</li>
 *     <li>禁止在单元测试（{@code api/} 与 {@code mapper/} 之外）使用 {@code @SpringBootTest} 或 Spring 容器切片注解（含父类继承）；</li>
 *     <li>禁止在 {@code api/} 集成测试包内使用 {@code Mockito.mock/spy/mockStatic} 或 {@code @Mock/@Spy} 混写纯内存单测；</li>
 *     <li>禁止编写无有效终态断言或交互校验的空壳测试（裸调 {@code assertThat(x)} / {@code assertThatCode(...)} 未链式调用终态断言方法、或仅调用前置造数方法均会被拦截）。</li>
 * </ol>
 */
class TestHygieneRulesTest {

    private static final String SELF_INTERNAL_PREFIX = internalName(TestHygieneRulesTest.class) + "$";

    private static final Set<String> TEST_METHOD_ANNOTATION_DESCS = Set.of(
            desc(Test.class),
            desc(ParameterizedTest.class),
            desc(RepeatedTest.class),
            desc(TestFactory.class),
            desc(TestTemplate.class)
    );

    private static final String DISABLED_DESC = desc(Disabled.class);

    private static final Set<String> SPRING_CONTAINER_ANNOTATION_DESCS = Set.of(
            desc(SpringBootTest.class),
            "Lorg/springframework/boot/test/autoconfigure/web/servlet/WebMvcTest;",
            "Lorg/springframework/boot/test/autoconfigure/jdbc/JdbcTest;",
            "Lorg/springframework/boot/test/autoconfigure/data/redis/DataRedisTest;",
            "Lorg/springframework/test/context/ContextConfiguration;"
    );

    private static final Set<String> MOCKITO_FIELD_ANNOTATION_DESCS = Set.of(
            desc(Mock.class),
            desc(Spy.class)
    );

    private static final Set<String> ASSERTJ_ENTRY_FACTORIES = Set.of(
            "org/assertj/core/api/Assertions",
            "org/assertj/core/api/BDDAssertions",
            "org/assertj/core/api/AssertionsForClassTypes",
            "org/assertj/core/api/AssertionsForInterfaceTypes"
    );

    private static final Set<String> ASSERTJ_TERMINAL_ENTRY_METHODS = Set.of(
            "assertThatThrownBy",
            "assertThatNoException",
            "assertThatException",
            "assertThatExceptionOfType",
            "assertThatRuntimeException",
            "assertThatNullPointerException",
            "assertThatIllegalArgumentException",
            "assertThatIllegalStateException",
            "assertThatIOException",
            "fail",
            "failBecauseExceptionWasNotThrown"
    );

    private static final List<String> SETUP_HELPER_PREFIXES = List.of(
            "create", "login", "adminLogin", "prepare", "seed", "setup", "setUp", "init", "insert", "build", "make"
    );

    /**
     * 存量拼盘覆盖率测试类棘轮白名单（只减不增）：
     * 触及对应模块时应将其中的 Mockito 单测拆回同包 {@code *Test.java}，API 用例归入具体端别 {@code *ApiTest.java}。
     */
    private static final Set<String> LEGACY_COVERAGE_CLASS_ALLOWLIST = Set.of(
            "online.longlian.app.api.open.OpenApiCoverageApiTest"
    );

    /**
     * 存量在 {@code api/} 内混用纯内存 Mockito mock 的类棘轮白名单（只减不增）。
     */
    private static final Set<String> LEGACY_MOCK_IN_API_ALLOWLIST = Set.of(
            "online.longlian.app.api.open.OpenApiCoverageApiTest"
    );

    @Test
    void testSuiteShouldFollowBusinessDrivenHygieneRules() throws IOException {
        Path testClassesRoot = resolveTestClassesRoot();
        List<String> violations = new ArrayList<>();

        try (Stream<Path> walk = Files.walk(testClassesRoot)) {
            List<Path> classFiles = walk
                    .filter(path -> path.toString().endsWith(".class"))
                    .sorted()
                    .toList();
            assertThat(classFiles).as("test class files under %s", testClassesRoot).isNotEmpty();

            Map<String, ClassSummary> summaries = new LinkedHashMap<>();
            Set<String> presentFqcns = new HashSet<>();
            for (Path classFile : classFiles) {
                try (InputStream in = Files.newInputStream(classFile)) {
                    ClassSummary summary = readClassSummary(in);
                    summaries.put(summary.internalName, summary);
                    presentFqcns.add(summary.internalName.replace('/', '.'));
                }
            }

            for (String allowlisted : LEGACY_COVERAGE_CLASS_ALLOWLIST) {
                if (!presentFqcns.contains(allowlisted)) {
                    violations.add("LEGACY_COVERAGE_CLASS_ALLOWLIST 包含已不存在的类 " + allowlisted + "，请同步收口棘轮白名单");
                }
            }
            for (String allowlisted : LEGACY_MOCK_IN_API_ALLOWLIST) {
                if (!presentFqcns.contains(allowlisted)) {
                    violations.add("LEGACY_MOCK_IN_API_ALLOWLIST 包含已不存在的类 " + allowlisted + "，请同步收口棘轮白名单");
                }
            }

            for (ClassSummary summary : summaries.values()) {
                if (summary.internalName.startsWith(SELF_INTERNAL_PREFIX)) {
                    continue;
                }
                violations.addAll(evaluateClass(summary, summaries,
                        LEGACY_COVERAGE_CLASS_ALLOWLIST, LEGACY_MOCK_IN_API_ALLOWLIST));
            }
        }

        Collections.sort(violations);
        assertThat(violations)
                .as("测试代码违反业务驱动测试卫生规范（禁止拼盘 *Coverage* 测试、禁止 @Disabled 僵尸测试、"
                        + "禁止单测使用 Spring 容器、禁止 api/ 内混写纯内存 Mockito 单测、禁止无终态断言空壳测试）：")
                .isEmpty();
    }

    @Test
    void detectorShouldRejectCoverageSprawlDisabledMockInApiIncompleteAssertJAndAssertionlessTests() throws IOException {
        Map<String, ClassSummary> fixtures = new LinkedHashMap<>();
        for (Class<?> fixture : List.of(
                SampleCoverageSprawlFixture.class,
                SampleDisabledFixture.class,
                SampleUnitSpringBootFixture.class,
                SampleAssertionlessFixture.class,
                SampleFakeAssertPrefixHelperFixture.class,
                SampleBaseTestFixture.class,
                SampleInheritedHelperFixture.class,
                SampleValidTestFixture.class)) {
            ClassSummary summary = readClassSummary(fixture);
            fixtures.put(summary.internalName, summary);
        }
        ClassSummary incompleteAssertJ = readClassSummary(
                new ByteArrayInputStream(buildSyntheticIncompleteAssertJBytecode()));
        fixtures.put(incompleteAssertJ.internalName, incompleteAssertJ);

        assertThat(evaluateClass(fixtures.get(internalName(SampleCoverageSprawlFixture.class)),
                fixtures, Set.of(), Set.of()))
                .anyMatch(v -> v.contains("禁止使用 *Coverage* 拼盘命名"));

        assertThat(evaluateClass(fixtures.get(internalName(SampleDisabledFixture.class)),
                fixtures, Set.of(), Set.of()))
                .anyMatch(v -> v.contains("禁止提交 @Disabled 测试"));

        assertThat(evaluateClass(fixtures.get(internalName(SampleUnitSpringBootFixture.class)),
                fixtures, Set.of(), Set.of()))
                .anyMatch(v -> v.contains("单元测试禁止启动 Spring 容器"));

        assertThat(evaluateClass(fixtures.get(internalName(SampleAssertionlessFixture.class)),
                fixtures, Set.of(), Set.of()))
                .anyMatch(v -> v.contains("#runsCodeWithoutAnyAssertion 缺少有效终态断言或交互验证"));

        assertThat(evaluateClass(incompleteAssertJ, fixtures, Set.of(), Set.of()))
                .anyMatch(v -> v.contains("#danglingAssertThatCodeWithoutTerminalCheck 缺少有效终态断言或交互验证"));

        assertThat(evaluateClass(fixtures.get(internalName(SampleFakeAssertPrefixHelperFixture.class)),
                fixtures, Set.of(), Set.of()))
                .anyMatch(v -> v.contains("#callsEmptyHelperNamedAssertSomething 缺少有效终态断言或交互验证"));

        assertThat(evaluateClass(fixtures.get(internalName(SampleInheritedHelperFixture.class)),
                fixtures, Set.of(), Set.of()))
                .anyMatch(v -> v.contains("#onlyCallsInheritedCreateFixtureWithoutAsserting 缺少有效终态断言或交互验证"))
                .noneMatch(v -> v.contains("#callsInheritedExpectHelper"));

        assertThat(evaluateClass(fixtures.get(internalName(SampleValidTestFixture.class)),
                fixtures, Set.of(), Set.of()))
                .isEmpty();
    }

    private static List<String> evaluateClass(ClassSummary summary,
                                              Map<String, ClassSummary> allClasses,
                                              Set<String> coverageAllowlist,
                                              Set<String> mockInApiAllowlist) {
        List<String> violations = new ArrayList<>();
        String fqcn = summary.internalName.replace('/', '.');
        String topLevelFqcn = fqcn.contains("$") ? fqcn.substring(0, fqcn.indexOf('$')) : fqcn;
        String simpleBinaryName = fqcn.substring(fqcn.lastIndexOf('.') + 1);
        boolean inApiPackage = fqcn.startsWith("online.longlian.app.api.");
        boolean inMapperPackage = fqcn.startsWith("online.longlian.app.mapper.");

        if (simpleBinaryName.contains("Coverage") && !coverageAllowlist.contains(topLevelFqcn)) {
            violations.add(fqcn + " 禁止使用 *Coverage* 拼盘命名；请按被测业务类或接口端别归入对应 *Test / *ApiTest");
        }

        if (summary.classDisabled) {
            violations.add(fqcn + " 禁止提交 @Disabled 测试或手工调试脚本");
        }

        if (!inApiPackage && !inMapperPackage && hasSpringContainerInHierarchy(summary, allClasses, 0)) {
            violations.add(fqcn + " 单元测试禁止启动 Spring 容器（@SpringBootTest / @WebMvcTest / @ContextConfiguration 等）；需要容器/数据库的集成测试请放入 api/ 或 mapper/");
        }

        if (inApiPackage && summary.usesRawMockito && !mockInApiAllowlist.contains(topLevelFqcn)) {
            violations.add(fqcn + " 位于 api/ 集成测试包内，禁止使用纯内存 Mockito（mock/spy/mockStatic/@Mock/@Spy）混写单测；请下沉至对应业务包的 *Test.java");
        }

        for (MethodSummary method : summary.methods.values()) {
            if (method.disabled) {
                violations.add(fqcn + "#" + method.name + " 禁止提交 @Disabled 测试");
            }
            if (!method.isTestMethod) {
                continue;
            }
            if (!methodHasEffectiveAssertion(summary, method, allClasses, new HashSet<>())) {
                violations.add(fqcn + "#" + method.name
                        + " 缺少有效终态断言或交互验证（禁止只调方法或裸调 assertThat/assertThatCode 而不做终态校验；验证合法输入不抛异常请写 assertThatCode(...).doesNotThrowAnyException()）");
            }
        }

        return violations;
    }

    private static boolean hasSpringContainerInHierarchy(ClassSummary current,
                                                         Map<String, ClassSummary> allClasses,
                                                         int depth) {
        if (current == null || depth > 8) {
            return false;
        }
        if (current.hasSpringContainerAnnotation) {
            return true;
        }
        if (current.superName == null || "java/lang/Object".equals(current.superName)) {
            return false;
        }
        return hasSpringContainerInHierarchy(allClasses.get(current.superName), allClasses, depth + 1);
    }

    private static boolean methodHasEffectiveAssertion(ClassSummary declaringClass,
                                                       MethodSummary method,
                                                       Map<String, ClassSummary> allClasses,
                                                       Set<String> visited) {
        if (method.directAssertion) {
            return true;
        }
        String visitId = declaringClass.internalName + "#" + method.key;
        if (!visited.add(visitId) || visited.size() > 24) {
            return false;
        }

        for (MethodRef call : method.calls) {
            if (isSetupHelperName(call.name) && !call.name.startsWith("lambda$")) {
                continue;
            }
            ResolvedMethod target = resolveHelperMethod(declaringClass, call, allClasses);
            if (target != null && methodHasEffectiveAssertion(target.owner, target.method, allClasses, visited)) {
                return true;
            }
        }
        return false;
    }

    private static ResolvedMethod resolveHelperMethod(ClassSummary callerClass,
                                                      MethodRef call,
                                                      Map<String, ClassSummary> allClasses) {
        ClassSummary start = allClasses.get(call.owner);
        if (start == null && call.owner.equals(callerClass.internalName)) {
            start = callerClass;
        }
        ClassSummary cursor = start;
        int depth = 0;
        while (cursor != null && depth <= 8) {
            MethodSummary candidate = cursor.methods.get(call.key());
            if (candidate != null) {
                return new ResolvedMethod(cursor, candidate);
            }
            if (cursor.superName == null || "java/lang/Object".equals(cursor.superName)) {
                break;
            }
            cursor = allClasses.get(cursor.superName);
            depth++;
        }
        // 处理 @Nested 内部类调用外部宿主类的辅助方法（javac 生成 this$0 字段或外部类静态/桥接调用）
        if (callerClass.internalName.contains("$")) {
            String outerName = callerClass.internalName.substring(0, callerClass.internalName.lastIndexOf('$'));
            ClassSummary outer = allClasses.get(outerName);
            if (outer != null && !outerName.equals(call.owner)) {
                MethodSummary outerMethod = outer.methods.get(call.key());
                if (outerMethod != null) {
                    return new ResolvedMethod(outer, outerMethod);
                }
            }
        }
        return null;
    }

    private static boolean isSetupHelperName(String methodName) {
        for (String prefix : SETUP_HELPER_PREFIXES) {
            if (methodName.startsWith(prefix)
                    && (methodName.length() == prefix.length()
                    || Character.isUpperCase(methodName.charAt(prefix.length()))
                    || methodName.charAt(prefix.length()) == '_')) {
                return true;
            }
        }
        return false;
    }

    private static Path resolveTestClassesRoot() {
        try {
            Path testClassesDir = Paths.get(TestHygieneRulesTest.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI());
            return testClassesDir.resolve("online/longlian/app");
        } catch (Exception e) {
            throw new IllegalStateException("无法定位测试编译产物目录", e);
        }
    }

    private static String desc(Class<?> clazz) {
        return "L" + internalName(clazz) + ";";
    }

    private static String internalName(Class<?> clazz) {
        return clazz.getName().replace('.', '/');
    }

    private static ClassSummary readClassSummary(Class<?> clazz) throws IOException {
        String resource = "/" + internalName(clazz) + ".class";
        try (InputStream in = clazz.getResourceAsStream(resource)) {
            assertThat(in).as("bytecode for %s", clazz.getName()).isNotNull();
            return readClassSummary(in);
        }
    }

    private static ClassSummary readClassSummary(InputStream bytecode) throws IOException {
        ClassReader reader = new ClassReader(bytecode);
        ClassSummary summary = new ClassSummary();

        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
                summary.internalName = name;
                summary.superName = superName;
            }

            @Override
            public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                if (DISABLED_DESC.equals(descriptor)) {
                    summary.classDisabled = true;
                }
                if (SPRING_CONTAINER_ANNOTATION_DESCS.contains(descriptor)) {
                    summary.hasSpringContainerAnnotation = true;
                }
                return null;
            }

            @Override
            public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
                return new FieldVisitor(Opcodes.ASM9) {
                    @Override
                    public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                        if (MOCKITO_FIELD_ANNOTATION_DESCS.contains(desc)) {
                            summary.usesRawMockito = true;
                        }
                        return null;
                    }
                };
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                MethodSummary method = new MethodSummary(name + descriptor, name);
                summary.methods.put(method.key, method);
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                        if (TEST_METHOD_ANNOTATION_DESCS.contains(desc)) {
                            method.isTestMethod = true;
                        }
                        if (DISABLED_DESC.equals(desc)) {
                            method.disabled = true;
                        }
                        return null;
                    }

                    @Override
                    public void visitMethodInsn(int opcode, String owner, String mName, String mDesc, boolean isInterface) {
                        if (isRawMockitoFactoryCall(owner, mName)) {
                            summary.usesRawMockito = true;
                        }
                        if (isTerminalAssertionOrVerificationCall(owner, mName)) {
                            method.directAssertion = true;
                        }
                        method.calls.add(new MethodRef(owner, mName, mDesc));
                    }

                    @Override
                    public void visitInvokeDynamicInsn(String indyName, String indyDesc, Handle bsm, Object... bsmArgs) {
                        if ("java/lang/invoke/LambdaMetafactory".equals(bsm.getOwner()) && bsmArgs.length >= 2) {
                            if (bsmArgs[1] instanceof Handle target) {
                                if (isRawMockitoFactoryCall(target.getOwner(), target.getName())) {
                                    summary.usesRawMockito = true;
                                }
                                method.calls.add(new MethodRef(target.getOwner(), target.getName(), target.getDesc()));
                                if (isTerminalAssertionOrVerificationCall(target.getOwner(), target.getName())) {
                                    method.directAssertion = true;
                                }
                            }
                        }
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);

        return summary;
    }

    private static boolean isRawMockitoFactoryCall(String owner, String methodName) {
        return "org/mockito/Mockito".equals(owner)
                && ("mock".equals(methodName) || "spy".equals(methodName)
                || "mockStatic".equals(methodName) || "mockConstruction".equals(methodName));
    }

    private static boolean isTerminalAssertionOrVerificationCall(String owner, String methodName) {
        if (owner == null) {
            return false;
        }
        if (ASSERTJ_ENTRY_FACTORIES.contains(owner)) {
            return ASSERTJ_TERMINAL_ENTRY_METHODS.contains(methodName);
        }
        if (owner.startsWith("org/assertj/core/api/")
                || owner.startsWith("org/springframework/boot/test/context/assertj/")
                || owner.startsWith("org/springframework/boot/test/json/")) {
            // *Assert 实例上的链式方法：排除仅做描述/提取/导航的中间方法，要求存在真实校验方法
            return !("as".equals(methodName)
                    || "describedAs".equals(methodName)
                    || "withFailMessage".equals(methodName)
                    || "overridingErrorMessage".equals(methodName)
                    || "extracting".equals(methodName)
                    || "flatExtracting".equals(methodName)
                    || "filteredOn".equals(methodName)
                    || "usingComparator".equals(methodName)
                    || "usingRecursiveComparison".equals(methodName));
        }
        if ("org/junit/jupiter/api/Assertions".equals(owner)
                || "org/hamcrest/MatcherAssert".equals(owner)
                || owner.startsWith("io/restassured/response/Validatable")
                || "org/springframework/test/web/servlet/ResultActions".equals(owner)
                || owner.startsWith("com/tngtech/archunit/lang/")) {
            return true;
        }
        if ("org/mockito/Mockito".equals(owner) && methodName.startsWith("verify")) {
            return true;
        }
        if ("org/mockito/InOrder".equals(owner) && methodName.startsWith("verify")) {
            return true;
        }
        return "org/mockito/MockedStatic".equals(owner) && methodName.startsWith("verify");
    }

    private record MethodRef(String owner, String name, String desc) {
        String key() {
            return name + desc;
        }
    }

    private record ResolvedMethod(ClassSummary owner, MethodSummary method) {
    }

    private static final class MethodSummary {
        final String key;
        final String name;
        boolean isTestMethod;
        boolean disabled;
        boolean directAssertion;
        final List<MethodRef> calls = new ArrayList<>();

        MethodSummary(String key, String name) {
            this.key = key;
            this.name = name;
        }
    }

    private static final class ClassSummary {
        String internalName;
        String superName;
        boolean classDisabled;
        boolean hasSpringContainerAnnotation;
        boolean usesRawMockito;
        final Map<String, MethodSummary> methods = new LinkedHashMap<>();
    }

    @SuppressWarnings("unused")
    private static final class SampleCoverageSprawlFixture {
        @Test
        void ok() {
            assertThat(1).isEqualTo(1);
        }
    }

    @Disabled("manual")
    @SuppressWarnings("unused")
    private static final class SampleDisabledFixture {
        @Test
        void skipped() {
            assertThat(true).isTrue();
        }
    }

    @SpringBootTest
    @SuppressWarnings("unused")
    private static final class SampleUnitSpringBootFixture {
        @Test
        void bootsContainerInUnitPackage() {
            assertThat(true).isTrue();
        }
    }

    @SuppressWarnings("unused")
    private static final class SampleAssertionlessFixture {
        @Test
        void runsCodeWithoutAnyAssertion() {
            Math.max(1, 2);
        }
    }

    /**
     * 使用 ASM 动态构造「仅调用 Assertions.assertThat / assertThatCode 入口而未调用终态断言方法」的负向字节码夹具，
     * 避免在源码中手写不完整断言触发静态分析器告警。
     */
    private static byte[] buildSyntheticIncompleteAssertJBytecode() {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21, Opcodes.ACC_FINAL,
                "online/longlian/app/arch/SyntheticIncompleteAssertJTest",
                null, "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(0, "danglingAssertThatCodeWithoutTerminalCheck", "()V", null, null);
        mv.visitAnnotation(desc(Test.class), true).visitEnd();
        mv.visitCode();
        mv.visitInsn(Opcodes.ACONST_NULL);
        mv.visitMethodInsn(Opcodes.INVOKESTATIC,
                "org/assertj/core/api/Assertions",
                "assertThatCode",
                "(Lorg/assertj/core/api/ThrowableAssert$ThrowingCallable;)Lorg/assertj/core/api/AbstractThrowableAssert;",
                false);
        mv.visitInsn(Opcodes.POP);
        mv.visitIntInsn(Opcodes.BIPUSH, 123);
        mv.visitMethodInsn(Opcodes.INVOKESTATIC,
                "org/assertj/core/api/Assertions",
                "assertThat",
                "(I)Lorg/assertj/core/api/AbstractIntegerAssert;",
                false);
        mv.visitInsn(Opcodes.POP);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    @SuppressWarnings("unused")
    private static final class SampleFakeAssertPrefixHelperFixture {
        @Test
        void callsEmptyHelperNamedAssertSomething() {
            assertNothingInside();
        }

        private void assertNothingInside() {
            Math.min(1, 2);
        }
    }

    @SuppressWarnings("unused")
    private static class SampleBaseTestFixture {
        protected void createSeedRecord() {
            assertThat(1).isEqualTo(1);
        }

        protected void expectValidState(int actual) {
            assertThat(actual).isPositive();
        }
    }

    @SuppressWarnings("unused")
    private static final class SampleInheritedHelperFixture extends SampleBaseTestFixture {
        @Test
        void onlyCallsInheritedCreateFixtureWithoutAsserting() {
            createSeedRecord();
        }

        @Test
        void callsInheritedExpectHelper() {
            expectValidState(42);
        }
    }

    @SuppressWarnings("unused")
    private static final class SampleValidTestFixture {
        @Test
        void explicitNoThrowIsValid() {
            assertThatCode(() -> Math.max(1, 2)).doesNotThrowAnyException();
        }
    }
}
