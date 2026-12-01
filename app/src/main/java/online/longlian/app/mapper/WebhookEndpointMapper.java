package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.pojo.entity.WebhookEndpoint;
import org.apache.ibatis.annotations.Mapper;

/**
 * <p>
 * 组织级 Webhook 订阅端点表 Mapper 接口
 * </p>
 *
 * @author longlian
 * @since 
 */
@Mapper
public interface WebhookEndpointMapper extends BaseMapper<WebhookEndpoint> {

}
