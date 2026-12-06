package online.longlian.app.controller.open;

import lombok.RequiredArgsConstructor;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.pojo.bo.common.ResourceCreateParamsBO;
import online.longlian.app.pojo.bo.common.ResourceCreateResultBO;
import online.longlian.app.pojo.dto.open.OpenFileCreateDTO;
import online.longlian.app.pojo.vo.open.OpenFileCreateVO;
import org.springframework.stereotype.Service;

/**
 * 开放面上传资源创建（/open/v1/files）。
 * 复用站内 ResourceService 的全部大小与类型校验、storageKey 生成与预签名链接签发（standard #7/#10），
 * 本域收窄允许的业务类型（task_submit/cover/thumbnail），出参按站内 ResourceCreateVO 收窄、不外泄 storageKey。
 */
@Service
@RequiredArgsConstructor
public class OpenFileService {

    private final ResourceService resourceService;

    public OpenFileCreateVO createUpload(Long userId, Long orgId, OpenFileCreateDTO dto) {
        ResourceCreateResultBO result = resourceService.create(new ResourceCreateParamsBO(
                userId, orgId, dto.getFileName(), dto.getFileExt(),
                dto.getFileSize(), dto.getFileMime(), dto.getBizType()));
        OpenFileCreateVO vo = new OpenFileCreateVO();
        vo.setFileId(result.getFileId());
        vo.setUploadUrl(result.getUploadUrl());
        vo.setStorageType(result.getStorageType());
        vo.setContentDisposition(result.getContentDisposition());
        return vo;
    }
}
