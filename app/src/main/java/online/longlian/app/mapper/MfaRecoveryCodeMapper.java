package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.common.enumeration.MfaSubjectType;
import online.longlian.app.pojo.entity.MfaRecoveryCode;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface MfaRecoveryCodeMapper extends BaseMapper<MfaRecoveryCode> {

    default List<MfaRecoveryCode> findUnusedBySubject(MfaSubjectType subjectType, Long subjectId) {
        return selectList(new LambdaQueryWrapper<MfaRecoveryCode>()
                .eq(MfaRecoveryCode::getSubjectType, subjectType.name())
                .eq(MfaRecoveryCode::getSubjectId, subjectId)
                .isNull(MfaRecoveryCode::getUsedAt)
                .orderByAsc(MfaRecoveryCode::getId));
    }

    default int countUnusedBySubject(MfaSubjectType subjectType, Long subjectId) {
        Long count = selectCount(new LambdaQueryWrapper<MfaRecoveryCode>()
                .eq(MfaRecoveryCode::getSubjectType, subjectType.name())
                .eq(MfaRecoveryCode::getSubjectId, subjectId)
                .isNull(MfaRecoveryCode::getUsedAt));
        return count == null ? 0 : Math.toIntExact(count);
    }

    default int markUsedAtomically(Long id, LocalDateTime usedAt) {
        return update(null, new LambdaUpdateWrapper<MfaRecoveryCode>()
                .eq(MfaRecoveryCode::getId, id)
                .isNull(MfaRecoveryCode::getUsedAt)
                .set(MfaRecoveryCode::getUsedAt, usedAt));
    }

    default int deleteBySubject(MfaSubjectType subjectType, Long subjectId) {
        return delete(new LambdaQueryWrapper<MfaRecoveryCode>()
                .eq(MfaRecoveryCode::getSubjectType, subjectType.name())
                .eq(MfaRecoveryCode::getSubjectId, subjectId));
    }
}
