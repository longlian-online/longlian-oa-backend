package online.longlian.app.pojo.vo.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "组织协作概况成员分页响应")
public class OrgOverviewMemberPageVO {

    @Schema(description = "启用成员在手状态客观分桶计数")
    private OrgOverviewMemberLoadCountsVO counts;

    @Schema(description = "符合当前筛选条件的总成员数")
    private long total;

    @Schema(description = "当前页成员列表")
    private List<OrgOverviewMemberVO> list;
}
