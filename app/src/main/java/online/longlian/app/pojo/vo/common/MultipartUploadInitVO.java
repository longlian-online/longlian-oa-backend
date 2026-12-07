package online.longlian.app.pojo.vo.common;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.common.enumeration.StorageType;

@Data
@AllArgsConstructor
@Schema(description = "初始化分块上传响应")
public class MultipartUploadInitVO {

    @Schema(description = "上传模式：MULTIPART-分块上传，SINGLE-回退单次直传")
    private String mode;

    @JsonLongIdString
    @Schema(type = "string", description = "文件ID")
    private Long fileId;

    @Schema(description = "文件存储唯一标识（storageKey）")
    private String key;

    @Schema(description = "存储类型：1-本地存储，3-腾讯云COS")
    private StorageType storageType;

    @Schema(description = "COS 分块上传会话 ID（仅 MULTIPART 返回）")
    private String uploadId;

    @Schema(description = "单个分块大小（字节，仅 MULTIPART 返回）")
    private Long partSize;

    @Schema(description = "总分块数（仅 MULTIPART 返回）")
    private Integer partCount;

    @Schema(description = "单次预签名上传地址（仅 SINGLE 返回）")
    private String uploadUrl;

    @Schema(description = "单次上传需携带的 Content-Disposition 头值（仅 SINGLE 返回）")
    private String contentDisposition;
}
