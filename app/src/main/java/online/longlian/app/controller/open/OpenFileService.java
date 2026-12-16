package online.longlian.app.controller.open;

import online.longlian.app.infra.storage.MultipartUploadService;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.pojo.bo.common.MultipartAbortParamsBO;
import online.longlian.app.pojo.bo.common.MultipartCompleteParamsBO;
import online.longlian.app.pojo.bo.common.MultipartCompletedPartBO;
import online.longlian.app.pojo.bo.common.MultipartPartUrlResultBO;
import online.longlian.app.pojo.bo.common.MultipartPartUrlsParamsBO;
import online.longlian.app.pojo.bo.common.MultipartUploadInitResultBO;
import online.longlian.app.pojo.bo.common.ResourceCreateParamsBO;
import online.longlian.app.pojo.bo.common.ResourceCreateResultBO;
import online.longlian.app.pojo.dto.open.OpenFileCreateDTO;
import online.longlian.app.pojo.dto.open.OpenMultipartAbortDTO;
import online.longlian.app.pojo.dto.open.OpenMultipartCompleteDTO;
import online.longlian.app.pojo.dto.open.OpenMultipartPartUrlsDTO;
import online.longlian.app.pojo.vo.open.OpenFileCreateVO;
import online.longlian.app.pojo.vo.open.OpenMultipartPartUrlsVO;
import online.longlian.app.pojo.vo.open.OpenMultipartUploadInitVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 开放面上传资源创建与分块上传（/open/v1/files/**）。
 * 复用站内 ResourceService 与 MultipartUploadService 的大小/类型校验、storageKey 生成与预签名链接签发，
 * 本域收窄允许的业务类型（task_submit/project_attachment/cover/thumbnail），出参裁剪内部 storageKey。
 */
@Service
public class OpenFileService {

    private final ResourceService resourceService;
    private final MultipartUploadService multipartUploadService;

    @Autowired
    public OpenFileService(ResourceService resourceService,
                           MultipartUploadService multipartUploadService) {
        this.resourceService = resourceService;
        this.multipartUploadService = multipartUploadService;
    }

    public OpenFileService(ResourceService resourceService) {
        this(resourceService, null);
    }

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

    public OpenMultipartUploadInitVO initMultipartUpload(Long userId, Long orgId, OpenFileCreateDTO dto) {
        MultipartUploadInitResultBO result = multipartUploadService.init(new ResourceCreateParamsBO(
                userId, orgId, dto.getFileName(), dto.getFileExt(),
                dto.getFileSize(), dto.getFileMime(), dto.getBizType()));
        return new OpenMultipartUploadInitVO(
                result.mode(),
                result.fileId(),
                result.storageType(),
                result.uploadId(),
                result.partSize(),
                result.partCount(),
                result.uploadUrl(),
                result.contentDisposition());
    }

    public OpenMultipartPartUrlsVO signMultipartPartUrls(Long userId, Long orgId, OpenMultipartPartUrlsDTO dto) {
        List<MultipartPartUrlResultBO> urls = multipartUploadService.signPartUrls(new MultipartPartUrlsParamsBO(
                userId, orgId, dto.getFileId(), dto.getUploadId(), dto.getPartNumbers()));
        return new OpenMultipartPartUrlsVO(urls.stream()
                .map(item -> new OpenMultipartPartUrlsVO.PartUrlItemVO(item.partNumber(), item.uploadUrl()))
                .toList());
    }

    public void completeMultipartUpload(Long userId, Long orgId, OpenMultipartCompleteDTO dto) {
        List<MultipartCompletedPartBO> parts = dto.getParts().stream()
                .map(part -> new MultipartCompletedPartBO(part.getPartNumber(), part.getETag()))
                .toList();
        multipartUploadService.complete(new MultipartCompleteParamsBO(
                userId, orgId, dto.getFileId(), dto.getUploadId(), parts));
    }

    public void abortMultipartUpload(Long userId, Long orgId, OpenMultipartAbortDTO dto) {
        multipartUploadService.abort(new MultipartAbortParamsBO(
                userId, orgId, dto.getFileId(), dto.getUploadId()));
    }
}
