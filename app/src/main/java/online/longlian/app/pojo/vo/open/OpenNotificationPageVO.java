package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

import java.time.LocalDateTime;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口站内通知分页响应")
public class OpenNotificationPageVO {

    @Schema(description = "当前页通知列表（单页最多 20 条，未读优先、创建时间降序）")
    private List<NotificationItemVO> list;

    @Schema(description = "是否还有下一页")
    private boolean hasNext;

    @Schema(description = "当前收件箱未读通知总数")
    private long unreadCount;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "开放接口通知条目")
    public static class NotificationItemVO {

        @JsonLongIdString
        @Schema(type = "string", description = "通知ID")
        private Long id;

        @Schema(description = "通知类型编码（如 TASK_READY、TASK_ASSIGNED、TASK_REJECTED、TASK_COMPLETED、ITEM_COMPLETED、PROJECT_LEADER_TRANSFERRED 等）")
        private String kind;

        @JsonLongIdString
        @Schema(type = "string", description = "来源业务记录ID")
        private Long sourceId;

        @Schema(description = "通知标题标签")
        private String label;

        @Schema(description = "通知可读摘要文案")
        private String message;

        @Schema(description = "通知创建时间")
        private LocalDateTime createdAt;

        @Schema(description = "已读时间，未读为空")
        private LocalDateTime readAt;

        @Schema(description = "结构化业务来源信息，来源已删除时可能为空")
        private SourceVO source;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "通知关联业务来源")
    public static class SourceVO {

        @JsonLongIdString
        @Schema(type = "string", description = "关联企划ID")
        private Long projectId;

        @Schema(description = "关联企划标题")
        private String projectTitle;

        @JsonLongIdString
        @Schema(type = "string", description = "关联项目ID")
        private Long itemId;

        @Schema(description = "关联项目标题")
        private String itemTitle;

        @JsonLongIdString
        @Schema(type = "string", description = "关联任务实例ID")
        private Long taskInstanceId;

        @Schema(description = "关联任务槽位信息")
        private TaskSlotVO taskSlot;

        @Schema(description = "打回意见（仅任务打回通知有值）")
        private String reviewComment;

        @Schema(description = "申请人昵称（入组申请通知）")
        private String applicantName;

        @Schema(description = "发起人昵称（删除申请通知）")
        private String requesterName;

        @Schema(description = "删除申请目标类型")
        private String targetType;

        @Schema(description = "删除申请目标标题")
        private String targetTitle;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "通知关联任务槽位")
    public static class TaskSlotVO {

        @Schema(description = "节点名称")
        private String name;

        @Schema(description = "同阶段槽位序号")
        private Integer slotIndex;

        @Schema(description = "同阶段槽位总数")
        private Integer slotTotal;

        @Schema(description = "同名任务跨阶段位次")
        private Integer serialStep;
    }
}
