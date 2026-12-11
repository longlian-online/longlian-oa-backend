package online.longlian.app.common.enumeration;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Getter
@RequiredArgsConstructor
public enum OrgPermission {

    PROJECTS("org:projects", "企划管理", "内容与配置", "管理本组织企划列表与启停状态"),
    FILES("org:files", "文件管理", "内容与配置", "浏览、批量下载与弃置组织提交文件"),
    PROJECT_TYPES("org:project-types", "企划类型管理", "内容与配置", "维护组织企划类型与自定义表单"),
    PRESET_TAGS("org:preset-tags", "预制标签管理", "内容与配置", "维护组织预制标签"),
    PRESET_FIELDS("org:preset-fields", "表单字段管理", "内容与配置", "维护组织预置表单字段"),
    SITES("org:sites", "站点导航管理", "内容与配置", "维护组织站点导航分组、权重与启停配置"),
    MEMBERS("org:members", "成员管理", "成员与审核", "查看成员列表、任务统计与启停普通成员"),
    OVERVIEW("org:overview", "协作概况", "成员与审核", "查看组织整体进度、各环节情况与成员当前在手任务"),
    INVITES("org:invites", "邀请码管理", "成员与审核", "查看、生成与吊销组织邀请码"),
    APPLICATIONS("org:applications", "入组申请审核", "成员与审核", "查看并审核成员入组申请"),
    DELETION_REQUESTS("org:deletion-requests", "删除请求审核", "成员与审核", "查看并审核企划与项目删除申请"),
    TASKS("org:tasks", "原子任务管理", "流程与组织", "维护组织原子任务定义"),
    WORKFLOWS("org:workflows", "工作流模板管理", "流程与组织", "维护组织工作流模板"),
    WEBHOOKS("org:webhooks", "Webhook 管理", "流程与组织", "维护组织 Webhook 订阅与投递重放"),
    SETTINGS("org:settings", "组织设置", "流程与组织", "修改组织名称、头像与简介"),
    PLANNING_OVERRIDE("org:planning-override", "企划代管", "企划协作", "用户端跨企划代管（打回、分配、代提交、标记完成等）");

    private static final Map<String, OrgPermission> BY_CODE = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(OrgPermission::getCode, Function.identity()));

    private static final List<String> ALL_CODES = Arrays.stream(values())
            .map(OrgPermission::getCode)
            .toList();

    private final String code;
    private final String name;
    private final String groupName;
    private final String description;

    public static OrgPermission fromCode(String code) {
        OrgPermission permission = code == null ? null : BY_CODE.get(code.trim());
        if (permission == null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "存在无效的权限编码");
        }
        return permission;
    }

    public static OrgPermission findByCode(String code) {
        return code == null ? null : BY_CODE.get(code.trim());
    }

    public static List<String> allCodes() {
        return ALL_CODES;
    }
}
