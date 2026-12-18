package online.longlian.app.usecase.deletion;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import online.longlian.app.mapper.DeletionRequestMapper;
import online.longlian.app.pojo.bo.common.DeletionTargetRenamedEvent;
import online.longlian.app.pojo.entity.DeletionRequest;
import online.longlian.common.enumeration.DeletionTargetType;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class DeletionTargetRenamedListenerTest {

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), DeletionRequest.class);
    }

    @Test
    void shouldUpdatePendingTargetTitleWhenTargetRenamed() {
        DeletionRequestMapper mapper = mock(DeletionRequestMapper.class, Mockito.CALLS_REAL_METHODS);
        doReturn(1).when(mapper).update(isNull(), any());
        DeletionTargetRenamedListener listener = new DeletionTargetRenamedListener(mapper);
        LocalDateTime now = LocalDateTime.of(2026, 12, 17, 0, 0);

        listener.onTargetRenamed(new DeletionTargetRenamedEvent(
                10L, DeletionTargetType.ITEM, 20L, "第12话（修）", now));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<DeletionRequest>> captor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(mapper).update(isNull(), captor.capture());
        assertThat(captor.getValue().getSqlSet()).contains("target_title");
    }
}
