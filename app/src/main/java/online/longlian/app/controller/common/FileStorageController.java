package online.longlian.app.controller.common;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.annotation.NotWrap;
import online.longlian.app.common.properties.StorageProperties;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.enumeration.OrganizationDeclaration;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.bo.common.LocalFileReadParamsBO;
import online.longlian.app.pojo.bo.common.LocalFileReadResultBO;
import online.longlian.app.pojo.bo.common.MultipartAbortParamsBO;
import online.longlian.app.pojo.bo.common.MultipartCompleteParamsBO;
import online.longlian.app.pojo.bo.common.MultipartCompletedPartBO;
import online.longlian.app.pojo.bo.common.MultipartPartUrlResultBO;
import online.longlian.app.pojo.bo.common.MultipartPartUrlsParamsBO;
import online.longlian.app.pojo.bo.common.MultipartUploadInitResultBO;
import online.longlian.app.pojo.bo.common.ResourceCreateParamsBO;
import online.longlian.app.pojo.bo.common.ResourceCreateResultBO;
import online.longlian.app.pojo.dto.common.CreateFileReqDTO;
import online.longlian.app.pojo.dto.common.LocalFileReadDTO;
import online.longlian.app.pojo.dto.common.MultipartAbortReqDTO;
import online.longlian.app.pojo.dto.common.MultipartCompleteReqDTO;
import online.longlian.app.pojo.dto.common.MultipartPartUrlsReqDTO;
import online.longlian.app.pojo.vo.common.MultipartPartUrlsVO;
import online.longlian.app.pojo.vo.common.MultipartUploadInitVO;
import online.longlian.app.pojo.vo.common.ResourceCreateVO;
import online.longlian.app.infra.storage.LocalFileIngress;
import online.longlian.app.infra.storage.MultipartUploadService;
import online.longlian.app.infra.storage.ResourceService;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;

@Slf4j
@Tag(name = "文件上传接口", description = "文件预签名上传(用户端/管理端共用)，支持本地存储/COS")
@RequestMapping("/common/file")
@RestController
@RequiredArgsConstructor
public class FileStorageController {

    private final ResourceService resourceService;
    private final MultipartUploadService multipartUploadService;
    private final LocalFileIngress localFileIngress;
    private final StorageProperties storageProperties;
    private final Clock clock;

    @Operation(
        summary = "创建文件上传",
        description = "获取预签名上传地址，前端拿到 uploadUrl 后直接向存储服务上传文件，上传完成后将 fileId 传给业务接口"
    )
    @PostMapping("/upload")
    @ResponseMessage("获取成功")
    public ResourceCreateVO createFileUpload(@RequestBody @Valid CreateFileReqDTO createFileReqDTO,
                                             @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext) {
        ResourceCreateParamsBO params = new ResourceCreateParamsBO(
                sessionContext.userId(),
                sessionContext.orgId(),
                createFileReqDTO.getFileName(),
                createFileReqDTO.getFileExt(),
                createFileReqDTO.getFileSize(),
                createFileReqDTO.getFileMime(),
                createFileReqDTO.getBizType()
        );
        ResourceCreateResultBO resultBO = resourceService.create(params);
        ResourceCreateVO resourceCreateVO = new ResourceCreateVO(
                resultBO.getFileId(),
                resultBO.getUploadUrl(),
                resultBO.getKey(),
                resultBO.getStorageType(),
                resultBO.getContentDisposition());
        return resourceCreateVO;
    }

    @Operation(
        summary = "初始化分块上传",
        description = "COS 存储下创建分块上传会话；非 COS 存储自动回退返回单次预签名上传地址"
    )
    @PostMapping("/multipart/init")
    @ResponseMessage("初始化成功")
    public MultipartUploadInitVO initMultipartUpload(@RequestBody @Valid CreateFileReqDTO dto,
                                                     @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext) {
        ResourceCreateParamsBO params = new ResourceCreateParamsBO(
                sessionContext.userId(),
                sessionContext.orgId(),
                dto.getFileName(),
                dto.getFileExt(),
                dto.getFileSize(),
                dto.getFileMime(),
                dto.getBizType()
        );
        MultipartUploadInitResultBO result = multipartUploadService.init(params);
        return new MultipartUploadInitVO(
                result.mode(),
                result.fileId(),
                result.key(),
                result.storageType(),
                result.uploadId(),
                result.partSize(),
                result.partCount(),
                result.uploadUrl(),
                result.contentDisposition());
    }

    @Operation(
        summary = "批量获取分块上传预签名地址",
        description = "为指定分块编号列表签发带有效期的 COS PUT 预签名上传地址"
    )
    @PostMapping("/multipart/part-urls")
    @ResponseMessage("获取成功")
    public MultipartPartUrlsVO signMultipartPartUrls(@RequestBody @Valid MultipartPartUrlsReqDTO dto,
                                                     @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext) {
        List<MultipartPartUrlResultBO> urls = multipartUploadService.signPartUrls(new MultipartPartUrlsParamsBO(
                sessionContext.userId(),
                sessionContext.orgId(),
                dto.getFileId(),
                dto.getUploadId(),
                dto.getPartNumbers()
        ));
        return new MultipartPartUrlsVO(urls.stream()
                .map(item -> new MultipartPartUrlsVO.PartUrlItemVO(item.partNumber(), item.uploadUrl()))
                .toList());
    }

    @Operation(
        summary = "完成分块上传",
        description = "提交所有分块的 ETag 完成对象合并，并将资源状态推进为已上传待绑定"
    )
    @PostMapping("/multipart/complete")
    @ResponseMessage("上传完成")
    public void completeMultipartUpload(@RequestBody @Valid MultipartCompleteReqDTO dto,
                                        @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext) {
        List<MultipartCompletedPartBO> parts = dto.getParts().stream()
                .map(part -> new MultipartCompletedPartBO(part.getPartNumber(), part.getETag()))
                .toList();
        multipartUploadService.complete(new MultipartCompleteParamsBO(
                sessionContext.userId(),
                sessionContext.orgId(),
                dto.getFileId(),
                dto.getUploadId(),
                parts
        ));
    }

    @Operation(
        summary = "中止分块上传",
        description = "用户取消上传时中止远端分块任务并释放未合并分片"
    )
    @PostMapping("/multipart/abort")
    @ResponseMessage("已取消上传")
    public void abortMultipartUpload(@RequestBody @Valid MultipartAbortReqDTO dto,
                                     @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext) {
        multipartUploadService.abort(new MultipartAbortParamsBO(
                sessionContext.userId(),
                sessionContext.orgId(),
                dto.getFileId(),
                dto.getUploadId()
        ));
    }

    @Operation(
        summary = "本地上传文件",
        description = "客户端使用预签名 URL 直传文件内容到本地存储，需校验上传者身份与文件大小"
    )
    @PutMapping("/local")
    @UserSession(OrganizationDeclaration.NONE)
    @ResponseMessage("上传成功")
    public void uploadLocalFile(@Valid @ModelAttribute LocalFileReadDTO dto,
                                HttpServletRequest request) {
        try {
            localFileIngress.upload(
                    new LocalFileReadParamsBO(dto.getKey(), dto.getExpires(), dto.getSignature()),
                    request.getInputStream(),
                    request.getContentLengthLong());
        } catch (IOException e) {
            throw new IllegalStateException("无法读取上传内容", e);
        }
    }

    @Operation(
        summary = "读取本地文件",
        description = "通过带有效期和签名的链接读取文件，裸 key 不可读取"
    )
    @NotWrap
    @UserSession(OrganizationDeclaration.NONE)
    @GetMapping(value = "/local", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public ResponseEntity<Resource> readLocalFile(@Valid @ModelAttribute LocalFileReadDTO dto,
                                                  @RequestParam(value = "t", required = false) Long cdnTimestamp) {
        ResponseEntity.BodyBuilder response = ResponseEntity.ok();
        LocalFileReadResultBO result = localFileIngress.read(
                new LocalFileReadParamsBO(dto.getKey(), dto.getExpires(), dto.getSignature()));
        if (result.contentDisposition() != null) {
            response.header(HttpHeaders.CONTENT_DISPOSITION, result.contentDisposition());
        }
        CacheControl cacheControl = browserCacheControl(dto, cdnTimestamp);
        if (cacheControl != null) {
            response.cacheControl(cacheControl);
        }
        return response.body(result.content());
    }

    private CacheControl browserCacheControl(LocalFileReadDTO dto, Long cdnTimestamp) {
        StorageProperties.CdnConfig cdn = storageProperties.getCdn();
        if (cdn == null || !cdn.isEnabled() || cdnTimestamp == null || cdnTimestamp <= 0
                || cdn.getAuthTtlSeconds() <= 0 || cdnTimestamp > Long.MAX_VALUE - cdn.getAuthTtlSeconds()) {
            return null;
        }
        long now = clock.instant().getEpochSecond();
        long remainingSeconds = Math.min(dto.getExpires() - now, cdnTimestamp + cdn.getAuthTtlSeconds() - now);
        if (remainingSeconds <= 0) {
            return CacheControl.noStore();
        }
        return CacheControl.maxAge(Duration.ofSeconds(remainingSeconds)).mustRevalidate();
    }
}
