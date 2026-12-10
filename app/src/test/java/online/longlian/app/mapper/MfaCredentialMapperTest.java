package online.longlian.app.mapper;

import online.longlian.app.common.enumeration.MfaSubjectType;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class MfaCredentialMapperTest {

    @Test
    void shouldReturnEmptySetWithoutQueryWhenSubjectIdsEmptyOrNull() {
        MfaCredentialMapper mapper = Mockito.mock(MfaCredentialMapper.class, CALLS_REAL_METHODS);

        assertThat(mapper.findEnabledSubjectIds(MfaSubjectType.USER, null)).isEmpty();
        assertThat(mapper.findEnabledSubjectIds(MfaSubjectType.USER, List.of())).isEmpty();
        verify(mapper, never()).selectList(any());
    }
}
