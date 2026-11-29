package online.longlian.app.service.orgadmin.file.impl;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.pojo.bo.organization.file.OrgFileDiscardParamsBO;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.infra.storage.ResourceDeprecationService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * 组织文件弃置处理：校验归属后标记任务提交资源弃置，不修改提交 JSON。
 */
@Component
@RequiredArgsConstructor
class OrgFileDiscardHandler {

    private final OrgFileTreeSupport tree;
    private final TaskInstanceMapper taskInstanceMapper;
    private final ResourceDeprecationService resourceDeprecationService;
    private final Clock clock;

    @Transactional
    void discard(OrgFileDiscardParamsBO params) {
        if (params.getFieldKey() == null || params.getFieldKey().isBlank()) {
            throw new AppException(ResultCode.PARAM_ERROR, "提交字段不能为空");
        }
        TaskInstance instance = taskInstanceMapper.selectById(params.getTaskInstanceId());
        if (instance == null) {
            throw tree.missing("附件不存在");
        }
        tree.requireItem(instance.getItemId(), instance.getProjectId(), params.getOrgId());
        tree.requireCurrentField(instance, params.getFieldKey(), params.getFileId());
        // 不改提交 JSON。必填文件被清空会让任务详情无法读取；弃置后详情和历史版本显示为不可用。
        boolean deprecated = resourceDeprecationService.deprecateTaskSubmitFile(
                params.getFileId(), instance.getId(), params.getOrgId(), LocalDateTime.now(clock));
        if (!deprecated) {
            throw new AppException(ResultCode.OPERATION_FAIL, "文件仍被其他资料使用，不能删除");
        }
    }
}
