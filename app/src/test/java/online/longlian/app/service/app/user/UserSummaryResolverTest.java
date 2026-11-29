package online.longlian.app.service.app.user;

import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.common.ResourceReadUrlGetResultBO;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.service.resource.ImageResizePreset;
import online.longlian.app.service.resource.ResourceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserSummaryResolverTest {

    @Mock
    private UserMapper userMapper;
    @Mock
    private ResourceService resourceService;

    private UserSummaryResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new UserSummaryResolver(userMapper, resourceService);
    }

    @Test
    void resolveByIds_emptyOrInvalidIds_returnsEmptyWithoutQueries() {
        assertThat(resolver.resolveByIds(null)).isEmpty();
        assertThat(resolver.resolveByIds(List.of())).isEmpty();
        assertThat(resolver.resolveByIds(Arrays.asList(null, 0L, -1L))).isEmpty();
        verifyNoInteractions(userMapper, resourceService);
    }

    @Test
    void resolveByIds_batchesUsersAndAppliesAvatarResizePreset() {
        User u1 = User.builder().id(1L).username("alice").nickname("爱丽丝").email("a@example.com").avatarFileId(101L).build();
        User u2 = User.builder().id(2L).username("bob").nickname("鲍勃").email("b@example.com").avatarFileId(null).build();
        when(userMapper.selectBatchIds(List.of(1L, 2L))).thenReturn(List.of(u1, u2));
        when(resourceService.getResourceReadUrls(List.of(101L))).thenReturn(Map.of(
                101L, new ResourceReadUrlGetResultBO("https://cdn.example.com/101.webp", 100L, "avatar/101")));

        Map<Long, UserSummaryBO> result = resolver.resolveByIds(List.of(1L, 1L, 2L));

        assertThat(result).containsOnlyKeys(1L, 2L);
        assertThat(result.get(1L).nickname()).isEqualTo("爱丽丝");
        assertThat(result.get(1L).avatarUrl()).isEqualTo(ImageResizePreset.AVATAR.apply("https://cdn.example.com/101.webp"));
        assertThat(result.get(2L).avatarUrl()).isNull();
        verify(resourceService).getResourceReadUrls(List.of(101L));
    }

    @Test
    void resolveByIds_noAvatarFiles_skipsResourceService() {
        User u = User.builder().id(3L).username("carol").nickname("卡罗尔").avatarFileId(0L).build();
        when(userMapper.selectBatchIds(List.of(3L))).thenReturn(List.of(u));

        Map<Long, UserSummaryBO> result = resolver.resolveByIds(List.of(3L));
        assertThat(result.get(3L).avatarUrl()).isNull();
        verifyNoInteractions(resourceService);
    }

    @Test
    void resolveOne_andResolveAvatarUrl_handleNullAndValid() {
        assertThat(resolver.resolveOne(null)).isNull();
        assertThat(resolver.resolveOne(0L)).isNull();
        assertThat(resolver.resolveAvatarUrl(null)).isNull();
        assertThat(resolver.resolveAvatarUrl(0L)).isNull();

        when(resourceService.getResourceReadUrl(202L)).thenReturn("https://cdn.example.com/202.webp");
        assertThat(resolver.resolveAvatarUrl(202L))
                .isEqualTo(ImageResizePreset.AVATAR.apply("https://cdn.example.com/202.webp"));
    }
}
