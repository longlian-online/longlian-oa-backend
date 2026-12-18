package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.pojo.entity.DeletionRequest;
import online.longlian.common.enumeration.DeletionRequestStatus;
import online.longlian.common.enumeration.DeletionTargetType;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;

@Mapper
public interface DeletionRequestMapper extends BaseMapper<DeletionRequest> {

    default int updatePendingTargetTitle(Long orgId, DeletionTargetType targetType, Long targetId,
                                         String targetTitle, LocalDateTime updatedAt) {
        return update(null, new LambdaUpdateWrapper<DeletionRequest>()
                .eq(DeletionRequest::getOrgId, orgId)
                .eq(DeletionRequest::getTargetType, targetType)
                .eq(DeletionRequest::getTargetId, targetId)
                .eq(DeletionRequest::getStatus, DeletionRequestStatus.PENDING)
                .set(DeletionRequest::getTargetTitle, targetTitle)
                .set(DeletionRequest::getUpdatedAt, updatedAt));
    }
}
