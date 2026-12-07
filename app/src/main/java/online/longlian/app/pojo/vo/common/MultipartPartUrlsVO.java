package online.longlian.app.pojo.vo.common;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
@Schema(description = "批量分块上传预签名地址响应")
public class MultipartPartUrlsVO {

    @Schema(description = "分块预签名地址列表")
    private List<PartUrlItemVO> urls;

    @Data
    @AllArgsConstructor
    @Schema(description = "单个分块预签名地址")
    public static class PartUrlItemVO {

        @Schema(description = "分块编号（从 1 开始）")
        private Integer partNumber;

        @Schema(description = "该分块的 PUT 预签名上传地址")
        private String uploadUrl;
    }
}
