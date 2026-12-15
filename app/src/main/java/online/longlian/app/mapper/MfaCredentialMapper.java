package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.common.enumeration.MfaFactorType;
import online.longlian.app.common.enumeration.MfaSubjectType;
import online.longlian.app.pojo.entity.MfaCredential;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Mapper
public interface MfaCredentialMapper extends BaseMapper<MfaCredential> {

    String TOTP_CREDENTIAL_KEY = "totp";

    default List<MfaCredential> findBySubject(MfaSubjectType subjectType, Long subjectId) {
        return selectList(new LambdaQueryWrapper<MfaCredential>()
                .eq(MfaCredential::getSubjectType, subjectType.name())
                .eq(MfaCredential::getSubjectId, subjectId)
                .orderByAsc(MfaCredential::getCreatedAt));
    }

    default MfaCredential findTotpBySubject(MfaSubjectType subjectType, Long subjectId) {
        return selectOne(new LambdaQueryWrapper<MfaCredential>()
                .eq(MfaCredential::getSubjectType, subjectType.name())
                .eq(MfaCredential::getSubjectId, subjectId)
                .eq(MfaCredential::getFactorType, MfaFactorType.TOTP.name())
                .eq(MfaCredential::getCredentialKey, TOTP_CREDENTIAL_KEY)
                .last("LIMIT 1"));
    }

    default Set<Long> findEnabledSubjectIds(MfaSubjectType subjectType, Collection<Long> subjectIds) {
        if (subjectIds == null || subjectIds.isEmpty()) {
            return Collections.emptySet();
        }
        return selectList(new LambdaQueryWrapper<MfaCredential>()
                .select(MfaCredential::getSubjectId)
                .eq(MfaCredential::getSubjectType, subjectType.name())
                .in(MfaCredential::getSubjectId, subjectIds))
                .stream()
                .map(MfaCredential::getSubjectId)
                .collect(Collectors.toSet());
    }

    default int deleteBySubject(MfaSubjectType subjectType, Long subjectId) {
        return delete(new LambdaQueryWrapper<MfaCredential>()
                .eq(MfaCredential::getSubjectType, subjectType.name())
                .eq(MfaCredential::getSubjectId, subjectId));
    }

    default void markLastUsed(Long credentialId, LocalDateTime now) {
        update(null, new LambdaUpdateWrapper<MfaCredential>()
                .eq(MfaCredential::getId, credentialId)
                .set(MfaCredential::getLastUsedAt, now)
                .set(MfaCredential::getUpdatedAt, now));
    }
}
