package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.common.enumeration.StorageType;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口初始化分块上传响应（不含内部存储路径）")
public class OpenMultipartUploadInitVO {

    @Schema(description = "上传模式：MULTIPART-分块上传，SINGLE-自动回退单次直传")
    private String mode;

    @JsonLongIdString
    @Schema(type = "string", description = "文件ID")
    private Long fileId;

    @Schema(description = "存储类型：LOCAL / COS")
    private StorageType storageType;

    @Schema(description = "分块上传会话 ID（仅 MULTIPART 模式有值）")
    private String uploadId;

    @Schema(description = "单个分块大小（字节，仅 MULTIPART 模式有值）")
    private Long partSize;

    @Schema(description = "总分块数（仅 MULTIPART 模式有值）")
    private Integer partCount;

    @Schema(description = "单次预签名上传地址（仅 SINGLE 回退模式有值）")
    private String uploadUrl;

    @Schema(description = "单次直传需携带的 Content-Disposition 头值（仅 SINGLE 回退模式有值）")
    private String contentDisposition;
}
