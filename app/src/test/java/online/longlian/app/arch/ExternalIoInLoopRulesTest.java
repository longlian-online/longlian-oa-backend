package online.longlian.app.arch;

import online.longlian.app.common.annotation.AllowExternalIoInLoop;
import online.longlian.app.infra.storage.StorageService;
import online.longlian.app.mapper.ResourceMapper;
import online.longlian.app.pojo.bo.common.ResourceProbeParamsBO;
import org.junit.jupiter.api.Test;
import org.springframework.asm.AnnotationVisitor;
import org.springframework.asm.ClassReader;
import org.springframework.asm.ClassVisitor;
import org.springframework.asm.Handle;
import org.springframework.asm.Label;
import org.springframework.asm.MethodVisitor;
import org.springframework.asm.Opcodes;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 架构守门测试：禁止在循环或集合迭代回调中直接/间接操作外部资源（数据库、HTTP、Redis、对象存储远程 IO、邮件等）。
 * <p>
 * 确有特殊理由（如游标分页、有限次冲突重试、第三方接口无批量能力）时，必须在对应方法上显式标注
 * {@link AllowExternalIoInLoop @AllowExternalIoInLoop(reason = "...")} 并写明原因。
 */
class ExternalIoInLoopRulesTest {

    private static final String ALLOW_ANNOTATION_DESC =
            "L" + AllowExternalIoInLoop.class.getName().replace('.', '/') + ";";

    private static final Set<String> STORAGE_REMOTE_IO_METHODS = Set.of(
            "probe", "delete", "findContentLength",
            "initiateMultipartUpload", "completeMultipartUpload", "abortMultipartUpload");

    /**
     * 存量历史基线（按「只减不增」原则管控）：禁止往此列表新增任何方法。
     * 触及对应模块时应优先改为批量读写或经评审后显式标注 {@link AllowExternalIoInLoop}，并从基线移除。
     */
    private static final Set<String> LEGACY_ALLOWLIST = Set.of(
            "online.longlian.app.infra.outbox.OutboxService#enqueueAll",
            "online.longlian.app.infra.storage.ResourceDeprecationService#deprecateUnreferenced",
            "online.longlian.app.infra.storage.ResourceReadMetadataCache#putAll",
            "online.longlian.app.infra.storage.ResourceService#bindResources",
            "online.longlian.app.infra.storage.UnboundResourceCleanupService#cleanupAbandoned",
            "online.longlian.app.infra.storage.UnboundResourceCleanupService#cleanupUnbound",
            "online.longlian.app.infra.storage.UnboundResourceCleanupService#reconcileSizes",
            "online.longlian.app.service.auth.RefreshSessionStore#deleteAllUnlocked",
            "online.longlian.app.service.project.ProjectWorkflowPresetService#updatePreset",
            "online.longlian.app.service.project.type.ProjectTypeCustomFormService#replace",
            "online.longlian.app.service.rbac.OrgRbacService#assignMemberRoles",
            "online.longlian.app.service.rbac.OrgRoleService#replaceRolePermissions",
            "online.longlian.app.service.webhook.OrgWebhookService#insertEndpointEvents",
            "online.longlian.app.service.workflow.flow.ItemTaskFlowEditor#update",
            "online.longlian.app.service.workflow.flow.ItemTaskFlowInitializer#createFromDraft",
            "online.longlian.app.service.workflow.item.ItemService#deleteProjectItemsForReview",
            "online.longlian.app.service.workflow.template.TaskTemplateHandler#updateTaskTemplate",
            "online.longlian.app.service.workflow.template.TaskTemplateService#createTaskTemplate",
            "online.longlian.app.usecase.notification.InboxNotificationService#createBatch",
            "online.longlian.app.usecase.orgfile.OrgFileDownloadHandler#expand",
            "online.longlian.app.usecase.orgfile.OrgFileDownloadHandler#resolveType",
            "online.longlian.app.usecase.webhook.OrgWebhookEventSubscriber#onEvent",
            "online.longlian.app.usecase.workshop.ProjectWorkshopService#createWorkshopTaskTemplate",
            "online.longlian.app.usecase.workshop.WorkshopProjectHandler#insertNewNodes"
    );

    @Test
    void productionLoopsShouldNotInvokeExternalIoWithoutJustification() throws IOException {
        Path classesRoot = resolveProductionClassesRoot();
        List<String> violations = new ArrayList<>();

        try (Stream<Path> walk = Files.walk(classesRoot)) {
            List<Path> classFiles = walk
                    .filter(path -> path.toString().endsWith(".class"))
                    .sorted()
                    .toList();
            assertThat(classFiles).as("production class files under %s", classesRoot).isNotEmpty();

            for (Path classFile : classFiles) {
                try (InputStream inputStream = Files.newInputStream(classFile)) {
                    violations.addAll(analyzeClass(inputStream, LEGACY_ALLOWLIST));
                }
            }
        }

        assertThat(violations)
                .as("禁止在循环或集合迭代回调中操作外部资源（数据库/HTTP/Redis/对象存储远程 IO/邮件）。"
                        + "请改为批量读写；确有特殊理由请标注 @AllowExternalIoInLoop(reason = \"...\")")
                .isEmpty();
    }

    @Test
    void detectorShouldCatchDirectHelperAndStreamLambdaExternalIoAndValidateAnnotation() throws IOException {
        List<String> violations = analyzeClass(SampleFixtures.class, Set.of());

        assertThat(violations).anyMatch(v -> v.contains("#directMapperLoop") && v.contains("ResourceMapper#selectById"));
        assertThat(violations).anyMatch(v -> v.contains("#helperDelegatedLoop") && v.contains("StorageService#probe"));
        assertThat(violations).anyMatch(v -> v.contains("#streamForEachLoop") && v.contains("StorageService#delete"));
        assertThat(violations).anyMatch(v -> v.contains("#blankReasonAnnotation") && v.contains("reason 不能为空"));

        assertThat(violations).noneMatch(v -> v.contains("#justifiedLoop"));
        assertThat(violations).noneMatch(v -> v.contains("#localUrlSigningInLoop"));
        assertThat(violations).noneMatch(v -> v.contains("#noLoopSingleCall"));
    }

    private static Path resolveProductionClassesRoot() {
        try {
            Path classesDir = Paths.get(AllowExternalIoInLoop.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI());
            return classesDir.resolve("online/longlian/app");
        } catch (Exception e) {
            throw new IllegalStateException("无法定位生产类目录", e);
        }
    }

    private static List<String> analyzeClass(Class<?> clazz, Set<String> allowlist) throws IOException {
        String resource = "/" + clazz.getName().replace('.', '/') + ".class";
        try (InputStream inputStream = clazz.getResourceAsStream(resource)) {
            assertThat(inputStream).as("class bytecode for %s", clazz.getName()).isNotNull();
            return analyzeClass(inputStream, allowlist);
        }
    }

    private static List<String> analyzeClass(InputStream bytecode, Set<String> allowlist) throws IOException {
        ClassReader reader = new ClassReader(bytecode);
        Map<String, MethodInfo> methods = new LinkedHashMap<>();
        String[] classNameHolder = new String[1];

        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
                classNameHolder[0] = name;
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                MethodInfo info = new MethodInfo(name + descriptor, name);
                methods.put(info.key, info);
                return new MethodVisitor(Opcodes.ASM9) {
                    int pos = 0;
                    final Map<Label, Integer> labelPositions = new HashMap<>();
                    final List<JumpSite> jumps = new ArrayList<>();

                    @Override
                    public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                        if (!ALLOW_ANNOTATION_DESC.equals(desc)) {
                            return null;
                        }
                        info.annotatedAllow = true;
                        return new AnnotationVisitor(Opcodes.ASM9) {
                            @Override
                            public void visit(String attrName, Object value) {
                                if ("reason".equals(attrName) && value instanceof String text) {
                                    info.allowReason = text;
                                }
                            }
                        };
                    }

                    @Override
                    public void visitLabel(Label label) {
                        labelPositions.put(label, pos++);
                    }

                    @Override
                    public void visitJumpInsn(int opcode, Label label) {
                        jumps.add(new JumpSite(pos++, label));
                    }

                    @Override
                    public void visitMethodInsn(int opcode, String owner, String mName, String mDesc, boolean isInterface) {
                        info.calls.add(new CallSite(pos++, owner, mName, mDesc));
                        if (isExternalIo(owner, mName)) {
                            info.directIo.add(shortOwner(owner) + "#" + mName);
                        }
                        if (owner.equals(classNameHolder[0])) {
                            info.sameClassCalls.add(mName + mDesc);
                        }
                        if (isIteratingCall(owner, mName)) {
                            info.hasIteratingCall = true;
                        }
                    }

                    @Override
                    public void visitInvokeDynamicInsn(String indyName, String indyDesc, Handle bsm, Object... bsmArgs) {
                        if ("java/lang/invoke/LambdaMetafactory".equals(bsm.getOwner())
                                && bsmArgs.length >= 2
                                && bsmArgs[1] instanceof Handle target
                                && target.getOwner().equals(classNameHolder[0])) {
                            info.lambdaTargetsInClass.add(target.getName() + target.getDesc());
                        }
                        pos++;
                    }

                    @Override
                    public void visitEnd() {
                        for (JumpSite jump : jumps) {
                            Integer targetPos = labelPositions.get(jump.target());
                            if (targetPos != null && targetPos <= jump.pos()) {
                                info.loops.add(new int[]{targetPos, jump.pos()});
                            }
                        }
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);

        String fqcn = classNameHolder[0].replace('/', '.');
        Map<String, Set<String>> transitiveIo = computeTransitiveIo(methods);
        List<String> violations = new ArrayList<>();

        for (MethodInfo method : methods.values()) {
            if (method.name.startsWith("lambda$")) {
                continue;
            }
            if (method.annotatedAllow && (method.allowReason == null || method.allowReason.isBlank())) {
                violations.add(fqcn + "#" + method.name + " 标注了 @AllowExternalIoInLoop 但 reason 不能为空");
                continue;
            }
            if (method.annotatedAllow) {
                continue;
            }
            Set<String> loopIo = collectLoopExternalIo(classNameHolder[0], method, transitiveIo);
            if (loopIo.isEmpty()) {
                continue;
            }
            String methodId = fqcn + "#" + method.name;
            if (allowlist.contains(methodId)) {
                continue;
            }
            violations.add(methodId + " 在循环内调用外部资源: " + loopIo);
        }

        Collections.sort(violations);
        return violations;
    }

    private static Map<String, Set<String>> computeTransitiveIo(Map<String, MethodInfo> methods) {
        Map<String, Set<String>> closure = new HashMap<>();
        for (Map.Entry<String, MethodInfo> entry : methods.entrySet()) {
            closure.put(entry.getKey(), new LinkedHashSet<>(entry.getValue().directIo));
        }
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Map.Entry<String, MethodInfo> entry : methods.entrySet()) {
                Set<String> current = closure.get(entry.getKey());
                for (String callee : entry.getValue().sameClassCalls) {
                    Set<String> calleeIo = closure.get(callee);
                    if (calleeIo != null && current.addAll(calleeIo)) {
                        changed = true;
                    }
                }
            }
        }
        return closure;
    }

    private static Set<String> collectLoopExternalIo(String internalClassName,
                                                     MethodInfo method,
                                                     Map<String, Set<String>> transitiveIo) {
        Set<String> detected = new LinkedHashSet<>();
        if (!method.loops.isEmpty()) {
            for (CallSite call : method.calls) {
                if (!isInsideAnyLoop(call.pos(), method.loops)) {
                    continue;
                }
                if (isExternalIo(call.owner(), call.name())) {
                    detected.add(shortOwner(call.owner()) + "#" + call.name());
                } else if (call.owner().equals(internalClassName)) {
                    Set<String> helperIo = transitiveIo.get(call.name() + call.desc());
                    if (helperIo != null) {
                        detected.addAll(helperIo);
                    }
                }
            }
        }
        if (method.hasIteratingCall) {
            for (String lambdaKey : method.lambdaTargetsInClass) {
                Set<String> lambdaIo = transitiveIo.get(lambdaKey);
                if (lambdaIo != null) {
                    detected.addAll(lambdaIo);
                }
            }
        }
        return detected;
    }

    private static boolean isInsideAnyLoop(int pos, List<int[]> loops) {
        for (int[] range : loops) {
            if (pos >= range[0] && pos <= range[1]) {
                return true;
            }
        }
        return false;
    }

    private static boolean isExternalIo(String owner, String methodName) {
        if (owner == null || owner.contains("$")) {
            return false;
        }
        if (owner.startsWith("online/longlian/app/mapper/")
                || "com/baomidou/mybatisplus/core/mapper/BaseMapper".equals(owner)
                || owner.startsWith("org/springframework/jdbc/core/")
                || owner.startsWith("java/net/http/")
                || owner.startsWith("org/springframework/web/client/")
                || owner.startsWith("okhttp3/")
                || "com/qcloud/cos/COSClient".equals(owner)
                || "online/longlian/app/infra/webhook/WebhookDeliveryClient".equals(owner)
                || ("online/longlian/app/infra/mail/SmtpMailClient".equals(owner) && "send".equals(methodName))
                || owner.startsWith("org/springframework/data/redis/core/")
                || owner.startsWith("org/redisson/api/")
                || owner.startsWith("org/springframework/mail/")) {
            return true;
        }
        return "online/longlian/app/infra/storage/StorageService".equals(owner)
                && STORAGE_REMOTE_IO_METHODS.contains(methodName);
    }

    private static boolean isIteratingCall(String owner, String methodName) {
        if ("forEach".equals(methodName) || "forEachOrdered".equals(methodName)) {
            return true;
        }
        return "java/util/stream/Stream".equals(owner)
                && ("map".equals(methodName) || "flatMap".equals(methodName)
                || "filter".equals(methodName) || "peek".equals(methodName)
                || "anyMatch".equals(methodName) || "allMatch".equals(methodName)
                || "noneMatch".equals(methodName));
    }

    private static String shortOwner(String owner) {
        int slash = owner.lastIndexOf('/');
        return slash >= 0 ? owner.substring(slash + 1) : owner;
    }

    private record CallSite(int pos, String owner, String name, String desc) {
    }

    private record JumpSite(int pos, Label target) {
    }

    private static final class MethodInfo {
        final String key;
        final String name;
        final List<int[]> loops = new ArrayList<>();
        final List<CallSite> calls = new ArrayList<>();
        final List<String> lambdaTargetsInClass = new ArrayList<>();
        final Set<String> directIo = new LinkedHashSet<>();
        final Set<String> sameClassCalls = new LinkedHashSet<>();
        boolean hasIteratingCall;
        boolean annotatedAllow;
        String allowReason;

        MethodInfo(String key, String name) {
            this.key = key;
            this.name = name;
        }
    }

    @SuppressWarnings("unused")
    private static final class SampleFixtures {
        private final ResourceMapper mapper;
        private final StorageService storage;

        SampleFixtures(ResourceMapper mapper, StorageService storage) {
            this.mapper = mapper;
            this.storage = storage;
        }

        void directMapperLoop(List<Long> ids) {
            for (Long id : ids) {
                mapper.selectById(id);
            }
        }

        void helperDelegatedLoop(List<String> keys) {
            for (String key : keys) {
                probeOne(key);
            }
        }

        private void probeOne(String key) {
            storage.probe(new ResourceProbeParamsBO(key, 1L, "image/png"));
        }

        void streamForEachLoop(List<String> keys) {
            keys.forEach(key -> storage.delete(key));
        }

        @AllowExternalIoInLoop(reason = "   ")
        void blankReasonAnnotation(List<Long> ids) {
            for (Long id : ids) {
                mapper.selectById(id);
            }
        }

        @AllowExternalIoInLoop(reason = "测试用合法豁免理由")
        void justifiedLoop(List<Long> ids) {
            for (Long id : ids) {
                mapper.selectById(id);
            }
        }

        List<String> localUrlSigningInLoop(List<String> keys) {
            List<String> urls = new ArrayList<>();
            for (String key : keys) {
                urls.add(storage.getResourceReadUrl(key));
            }
            return urls;
        }

        void noLoopSingleCall(Long id) {
            mapper.selectById(id);
        }
    }
}
