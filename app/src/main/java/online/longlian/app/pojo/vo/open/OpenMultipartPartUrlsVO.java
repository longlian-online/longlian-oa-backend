package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口分块上传预签名地址列表")
public class OpenMultipartPartUrlsVO {

    @Schema(description = "分块预签名上传地址列表")
    private List<PartUrlItemVO> urls;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "单个分块预签名上传地址")
    public static class PartUrlItemVO {

        @Schema(description = "分块编号（从 1 开始）")
        private Integer partNumber;

        @Schema(description = "该分块的 PUT 预签名直传地址")
        private String uploadUrl;
    }
}
