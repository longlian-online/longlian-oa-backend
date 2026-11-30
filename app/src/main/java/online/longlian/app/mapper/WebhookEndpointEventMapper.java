package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.pojo.entity.WebhookEndpointEvent;
import org.apache.ibatis.annotations.Mapper;

/**
 * <p>
 * Webhook 端点订阅事件表 Mapper 接口
 * </p>
 *
 * @author longlian
 * @since 
 */
@Mapper
public interface WebhookEndpointEventMapper extends BaseMapper<WebhookEndpointEvent> {

}
